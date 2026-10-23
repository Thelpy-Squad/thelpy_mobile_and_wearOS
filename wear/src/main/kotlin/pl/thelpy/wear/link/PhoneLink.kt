package pl.thelpy.wear.link

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.batch.UuidGenerator
import pl.thelpy.wear.di.ApplicationScope
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.outbox.PendingBatch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends the outbox to the phone (M9 brief §4). Only a nearby phone node is used (none → nothing is sent and nothing is
 * lost).
 *
 * - Moment marks go first and never wait behind batches: [markMoment] stores the mark and returns at once (the caller
 *   confirms it), then the mark is sent on its own short lock, in parallel with a batch flush that may be running.
 *   A mark is removed once the Data Layer accepted it (at most once; the phone's `mark()` is idempotent by id).
 * - Batches go in a flush: every pending batch oldest first, each as its own [WatchPaths.SENSOR_BATCH] message with
 *   attempts + 1, except a batch already sent less than one send interval ago (its ack may still be on the way).
 *   Batches stay until the phone's ack ([AckHandler]); an unacked one goes again on a later flush (the phone ingests
 *   idempotently by `batchId`). After a long disconnect a flush may take minutes.
 * - Callers that must not wait ([requestFlush]: the sensing pipeline, the status screen) hand the flush to one worker
 *   in the app scope; requests made while it runs are conflated into one more flush.
 * - When a flush or a mark finds no phone, the link listens for the phone to become reachable again
 *   ([MessageSender.phoneReachability], no polling) and then sends what waits.
 *
 * The time of the last send is kept in [LastSentStore]; [reset] deletes the queue and that history.
 */
@Suppress("TooManyFunctions", "LongParameterList") // Marks, flush worker, phone watch and reset share the locks.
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
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        /** One batch flush at a time; held for the whole flush. */
        private val flushLock = Mutex()

        /** Sending queued marks; held only for those few messages. Taken after [flushLock] when both are needed. */
        private val markLock = Mutex()

        /** Bumped by [reset]: a running flush stops before its next message. */
        private val resets = AtomicLong()

        @Volatile private var lastFlushAt: Instant? = null

        private val requested = AtomicReference<FlushTrigger?>(null)
        private val wakeUps = Channel<Unit>(Channel.CONFLATED)

        /** Started by the first [requestFlush], so a link nobody asks to flush leaves no coroutine behind. */
        private val flusher by lazy { scope.launch { runFlusher() } }
        private val watchingForPhone = AtomicBoolean(false)

        /** When something last reached the Data Layer ("Ostatnia wysyłka"), `null` if nothing was sent yet. */
        val lastSentAt: Flow<Instant?> = lastSent.lastSentAt

        /**
         * Asks the flush worker to look at the outbox for [trigger] and returns at once. Requests made while a flush
         * runs are conflated into one more flush ("always flush" triggers win over [FlushTrigger.CHECK]).
         */
        fun requestFlush(trigger: FlushTrigger = FlushTrigger.CHECK) {
            requested.getAndUpdate { pending ->
                if (pending == null ||
                    pending == FlushTrigger.CHECK
                ) {
                    trigger
                } else {
                    pending
                }
            }
            flusher.start() // Launches the worker on first use; no-op afterwards.
            wakeUps.trySend(Unit)
        }

        /** Flushes when [FlushPolicy] says so for [trigger]; [FlushResult.NotDue] otherwise. Waits for the flush. */
        suspend fun maybeFlush(trigger: FlushTrigger = FlushTrigger.CHECK): FlushResult =
            flushLock.withLock {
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

        /** Sends everything pending now, whatever the policy says, and waits for it. */
        suspend fun flush(): FlushResult = flushLock.withLock { flushLocked() }

        /**
         * "Oznacz moment": a new [MomentMarkEvent] (random id, now) is stored and returned at once, so the caller can
         * confirm it right away. It is then sent to the nearby phone without waiting for a running batch flush, and
         * a flush takes the pending batches with it. With no phone nearby it stays queued and goes as soon as the
         * phone is reachable again (or with the next flush). Stored before sending, so it survives the process dying
         * on the way.
         */
        suspend fun markMoment(): MomentMarkEvent {
            val mark = MomentMarkEvent(id = ids.next(), ts = clock.instant())
            outbox.enqueueMark(mark)
            scope.launch {
                guarded { sendQueuedMarks() }
                requestFlush(FlushTrigger.MOMENT_MARKED)
            }
            return mark
        }

        /** Sends the queued marks now (not the batches); returns how many the Data Layer accepted. */
        suspend fun sendQueuedMarks(): Int =
            markLock.withLock {
                if (outbox.pendingMarks().isEmpty()) return@withLock 0
                val node = sender.nearbyPhoneNode()
                if (node == null) {
                    watchForPhone()
                    0
                } else {
                    sendMarksLocked(node).accepted
                }
            }

        /**
         * "Usuń dane z zegarka": deletes every pending batch and mark (and the dropped counters) and forgets when the
         * last send happened. A running flush stops before its next message; the delete waits for that one.
         */
        suspend fun reset() {
            resets.incrementAndGet()
            flushLock.withLock {
                markLock.withLock {
                    outbox.clear()
                    lastFlushAt = null
                    lastSent.clear()
                }
            }
        }

        private suspend fun runFlusher() {
            while (true) {
                wakeUps.receive()
                val trigger = requested.getAndSet(null) ?: continue
                guarded { maybeFlush(trigger) }
            }
        }

        private suspend fun flushLocked(): FlushResult {
            val reset = resets.get()
            val node = sender.nearbyPhoneNode()
            if (node == null) {
                watchForPhone()
                return FlushResult.NoPhone
            }
            lastFlushAt = clock.instant()
            val marks = markLock.withLock { sendMarksLocked(node) }
            // A refused mark stops the flush: the batches wait for the next one.
            val batches = if (marks.complete) sendBatches(node, reset) else Delivery(accepted = 0, complete = false)
            if (batches.accepted > 0) lastSent.record(clock.instant())
            return if (marks.complete && batches.complete) {
                FlushResult.Sent(marks = marks.accepted, batches = batches.accepted)
            } else {
                FlushResult.Interrupted(marks = marks.accepted, batches = batches.accepted)
            }
        }

        private suspend fun sendMarksLocked(node: String): Delivery {
            val marks = outbox.pendingMarks()
            val delivery =
                sendInOrder(marks) { mark ->
                    sender
                        .send(node, WatchPaths.MOMENT_MARK, mark.json.encodeToByteArray())
                        .also { accepted -> if (accepted) outbox.removeMark(mark.id) }
                }
            if (delivery.accepted > 0) lastSent.record(clock.instant())
            return delivery
        }

        private suspend fun sendBatches(
            node: String,
            reset: Long,
        ): Delivery {
            val now = clock.instant()
            val resendAfter = interval.sendInterval()
            val batches = outbox.pendingBatches().filter { it.isDue(now, resendAfter) }
            return sendInOrder(batches) { batch ->
                if (resets.get() != reset) return@sendInOrder false
                outbox.recordAttempt(batch.batchId)
                sender.send(node, WatchPaths.SENSOR_BATCH, batch.json.encodeToByteArray())
            }
        }

        /** Never sent, or sent at least [resendAfter] ago without an ack. */
        private fun PendingBatch.isDue(
            now: Instant,
            resendAfter: Duration,
        ): Boolean = lastAttemptAt?.let { !now.isBefore(it.plus(resendAfter)) } ?: true

        /**
         * Listens (once at a time) for a nearby phone to become reachable, then sends the queued marks and asks for a
         * flush. The listener is registered only while something waits for the phone.
         */
        private fun watchForPhone() {
            if (!watchingForPhone.compareAndSet(false, true)) return
            scope.launch {
                val back =
                    try {
                        guarded { sender.phoneReachability().firstOrNull { reachable -> reachable } } == true
                    } finally {
                        watchingForPhone.set(false)
                    }
                if (back) {
                    guarded { sendQueuedMarks() }
                    requestFlush(FlushTrigger.CHECK)
                }
            }
        }

        /** Sends [items] in order until one is refused. */
        private inline fun <T> sendInOrder(
            items: List<T>,
            send: (T) -> Boolean,
        ): Delivery {
            var accepted = 0
            for (item in items) {
                if (!send(item)) return Delivery(accepted, complete = false)
                accepted++
            }
            return Delivery(accepted, complete = true)
        }

        /** Storage or Data Layer failures end this attempt only; the outbox keeps everything for the next one. */
        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private suspend fun <T> guarded(block: suspend () -> T): T? =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

        private data class Delivery(
            val accepted: Int,
            val complete: Boolean,
        )
    }

/** Outcome of one look at the outbox. */
internal sealed interface FlushResult {
    val messages: Int get() = 0

    /** The policy said not yet. */
    data object NotDue : FlushResult

    /** No nearby phone: nothing sent, everything kept. */
    data object NoPhone : FlushResult

    /** Everything due was handed to the Data Layer (acks come later). */
    data class Sent(
        val marks: Int,
        val batches: Int,
    ) : FlushResult {
        override val messages: Int get() = marks + batches
    }

    /** The Data Layer refused a message (or the data was deleted meanwhile); the rest stays for the next flush. */
    data class Interrupted(
        val marks: Int,
        val batches: Int,
    ) : FlushResult {
        override val messages: Int get() = marks + batches
    }
}
