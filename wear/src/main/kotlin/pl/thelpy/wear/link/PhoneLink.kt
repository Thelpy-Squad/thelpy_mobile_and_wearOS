package pl.thelpy.wear.link

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.batch.UuidGenerator
import pl.thelpy.wear.outbox.BatchOutbox
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends the outbox to the phone (M9 brief §4). [maybeFlush] asks [FlushPolicy]; [flush] sends to a nearby phone node
 * (none → nothing is sent and nothing is lost): queued marks first, then every pending batch oldest first, each as its
 * own [WatchPaths.SENSOR_BATCH] message with attempts + 1. Batches stay in the outbox until the phone's ack
 * ([AckHandler]); an unacked batch goes again on the next flush (the phone ingests idempotently by `batchId`).
 * The time of the last send is kept in [LastSentStore]; [reset] deletes the queue and that history.
 */
@Singleton
internal class PhoneLink
    @Inject
    constructor(
        private val outbox: BatchOutbox,
        private val sender: MessageSender,
        private val clock: Clock,
        private val interval: SendIntervalSource,
        private val ids: UuidGenerator,
        private val lastSent: LastSentStore,
    ) {
        private val mutex = Mutex()
        private var lastFlushAt: Instant? = null

        /** When something last reached the Data Layer ("Ostatnia wysyłka"), `null` if nothing was sent yet. */
        val lastSentAt: Flow<Instant?> = lastSent.lastSentAt

        /** Flushes when [FlushPolicy] says so for [trigger]; [FlushResult.NotDue] otherwise. */
        suspend fun maybeFlush(trigger: FlushTrigger = FlushTrigger.CHECK): FlushResult =
            mutex.withLock {
                val state =
                    FlushState(
                        oldestPendingWindowStart = outbox.oldestWindowStart(),
                        hasPendingMarks = outbox.pendingMarks().isNotEmpty(),
                        lastFlushAt = lastFlushAt,
                    )
                if (FlushPolicy.shouldFlush(trigger, state, clock.instant(), interval.sendInterval())) {
                    flushLocked()
                } else {
                    FlushResult.NotDue
                }
            }

        /** Sends everything pending now, whatever the policy says. */
        suspend fun flush(): FlushResult = mutex.withLock { flushLocked() }

        /**
         * "Oznacz moment": a new [MomentMarkEvent] (random id, now) goes to the nearby phone at once and takes the
         * pending batches with it. With no phone nearby it stays queued and goes with the next flush. The mark is
         * stored before sending, so it survives the process dying on the way.
         */
        suspend fun markMoment(): MarkResult {
            val mark = MomentMarkEvent(id = ids.next(), ts = clock.instant())
            outbox.enqueueMark(mark)
            maybeFlush(FlushTrigger.MOMENT_MARKED)
            val markId = mark.id.toString()
            return MarkResult(mark = mark, sent = outbox.pendingMarks().none { it.id == markId })
        }

        /**
         * "Usuń dane z zegarka": deletes every pending batch and mark (and the dropped counters) and forgets when the
         * last send happened. Waits for a running flush, so nothing is deleted halfway through one.
         */
        suspend fun reset() {
            mutex.withLock {
                outbox.clear()
                lastFlushAt = null
                lastSent.clear()
            }
        }

        private suspend fun flushLocked(): FlushResult {
            val node = sender.nearbyPhoneNode() ?: return FlushResult.NoPhone
            lastFlushAt = clock.instant()
            val marks = outbox.pendingMarks()
            val marksSent =
                sendInOrder(marks) { mark ->
                    sender
                        .send(node, WatchPaths.MOMENT_MARK, mark.json.encodeToByteArray())
                        .also { accepted -> if (accepted) outbox.removeMark(mark.id) }
                }
            // A refused mark stops the flush: the batches wait for the next one.
            val batches = if (marksSent == marks.size) outbox.pendingBatches() else emptyList()
            val batchesSent =
                sendInOrder(batches) { batch ->
                    outbox.recordAttempt(batch.batchId)
                    sender.send(node, WatchPaths.SENSOR_BATCH, batch.json.encodeToByteArray())
                }
            val result =
                if (marksSent == marks.size && batchesSent == batches.size) {
                    FlushResult.Sent(marks = marksSent, batches = batchesSent)
                } else {
                    FlushResult.Interrupted(marks = marksSent, batches = batchesSent)
                }
            if (result.messages > 0) lastSent.record(clock.instant())
            return result
        }

        /** Sends [items] in order until one is refused; returns how many were accepted. */
        private inline fun <T> sendInOrder(
            items: List<T>,
            send: (T) -> Boolean,
        ): Int {
            var accepted = 0
            for (item in items) {
                if (!send(item)) break
                accepted++
            }
            return accepted
        }
    }

/** Outcome of one look at the outbox. */
internal sealed interface FlushResult {
    val messages: Int get() = 0

    /** The policy said not yet. */
    data object NotDue : FlushResult

    /** No nearby phone: nothing sent, everything kept. */
    data object NoPhone : FlushResult

    /** Everything pending was handed to the Data Layer (acks come later). */
    data class Sent(
        val marks: Int,
        val batches: Int,
    ) : FlushResult {
        override val messages: Int get() = marks + batches
    }

    /** The Data Layer refused a message; the rest stays for the next flush. */
    data class Interrupted(
        val marks: Int,
        val batches: Int,
    ) : FlushResult {
        override val messages: Int get() = marks + batches
    }
}

/** The mark that was made and whether it already reached the Data Layer (else it is queued). */
internal data class MarkResult(
    val mark: MomentMarkEvent,
    val sent: Boolean,
)
