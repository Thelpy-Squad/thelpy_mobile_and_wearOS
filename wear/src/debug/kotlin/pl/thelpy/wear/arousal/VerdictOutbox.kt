package pl.thelpy.wear.arousal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.link.MessageSender
import java.io.File
import java.io.IOException
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arousal field test (debug builds only): the verdicts of the model steps, kept in `verdicts.json` until the nearby
 * phone has stored them. A verdict is kept for [RETENTION_MS] (24 h) from its `t`, then dropped. The phone acks by `t`
 * ([acknowledge]) and only an ack removes a verdict; a verdict is sent again when it was not acked within
 * [RESEND_AFTER_MS] of its last attempt. A message holds at most [ArousalVerdictCodec.MAX_PER_MESSAGE] verdicts, oldest
 * first, and goes only to the nearby phone that [MessageSender] reports. [observeSent] counts the verdicts the Data
 * Layer accepted since install or the last [clear]; a refused send is not counted and its verdicts wait.
 *
 * All state is guarded by [stateLock]. [sending] is held while a send runs, so a second [sendPending] returns at once.
 * Writes go through a `.tmp` file and a rename; a missing or corrupt file starts empty.
 */
@Suppress("TooManyFunctions") // One operation per verdict action (add, send, ack, retention, clear) and the file I/O.
@Singleton
internal class VerdictOutbox
    @Inject
    constructor(
        private val directory: ArousalDirectory,
        private val sender: MessageSender,
        private val clock: Clock,
        @param:IoDispatcher private val io: CoroutineDispatcher,
    ) : VerdictQueue {
        /** Guards the state below and every write of the file. */
        private val stateLock = Mutex()

        /** Held while a send runs. */
        private val sending = Mutex()

        /** Verdicts by `t`, ascending. Filled from the file on first use ([ensureLoaded]). */
        private val verdicts = mutableListOf<WireVerdict>()

        private var loaded = false
        private var sent = 0L
        private val sentFlow = MutableStateFlow(0L)

        /** Last send attempt of each verdict (epoch ms), in memory only. */
        private val lastAttempt = HashMap<Long, Long>()

        /** Bumped by [clear]: a send that was in flight then is not counted. */
        private var generation = 0L

        /** Verdicts the Data Layer accepted since install or the last delete (persisted); loads the file first. */
        fun observeSent(): Flow<Long> =
            flow {
                stateLock.withLock { ensureLoaded() }
                emitAll(sentFlow)
            }

        override suspend fun add(verdict: WireVerdict) {
            stateLock.withLock {
                ensureLoaded()
                upsert(verdict)
                pruneExpired(clock.millis())
                persist()
            }
        }

        override suspend fun sendPending() {
            if (!sending.tryLock()) return
            try {
                sender.nearbyPhoneNode()?.let { sendDue(it) }
            } finally {
                sending.unlock()
            }
        }

        override suspend fun clear() {
            stateLock.withLock {
                loaded = true
                generation++
                verdicts.clear()
                lastAttempt.clear()
                sent = 0
                sentFlow.value = 0
                withContext(io) {
                    file.delete()
                    tempFile.delete()
                }
            }
        }

        /** The stored verdicts, oldest first. Drops the expired ones first. */
        suspend fun pending(): List<WireVerdict> =
            stateLock.withLock {
                ensureLoaded()
                if (pruneExpired(clock.millis())) persistQuietly()
                verdicts.toList()
            }

        /** Removes the verdicts with these t; true when any was removed. */
        suspend fun acknowledge(times: List<Long>): Boolean =
            stateLock.withLock {
                ensureLoaded()
                val acked = times.toSet()
                val removed = removeWhere { it.t in acked }
                if (removed) persistQuietly()
                removed
            }

        /** Loads the file once. Call under [stateLock]. */
        @Suppress("RedundantSuspendModifier") // False positive: withContext suspends.
        private suspend fun ensureLoaded() {
            if (loaded) return
            val stored = withContext(io) { readFile() }
            verdicts.clear()
            verdicts += stored.verdicts.sortedBy { it.t }.distinctBy { it.t }
            sent = stored.sent
            sentFlow.value = sent
            loaded = true
        }

        /** The stored state, or an empty one when the file is missing, unreadable or not an outbox file. */
        private fun readFile(): OutboxFile {
            if (!file.isFile) return OutboxFile()
            return try {
                ArousalVerdictCodec.json.decodeFromString(OutboxFile.serializer(), file.readText())
            } catch (_: IOException) {
                OutboxFile()
            } catch (_: IllegalArgumentException) {
                // SerializationException is one: a file of another shape, or a write that was cut short.
                OutboxFile()
            }
        }

        /** Writes the state to the file. Call under [stateLock]; an I/O failure propagates. */
        @Suppress("RedundantSuspendModifier") // False positive: withContext suspends.
        private suspend fun persist() {
            val state = OutboxFile(sent = sent, verdicts = verdicts.toList())
            val text = ArousalVerdictCodec.json.encodeToString(OutboxFile.serializer(), state)
            withContext(io) { writeAtomically(text) }
        }

        /** [persist] for the paths that go on without the file: an I/O failure keeps the change in memory only. */
        private suspend fun persistQuietly() {
            try {
                persist()
            } catch (_: IOException) {
                // The in-memory state stands; the next write tries the file again.
            }
        }

        /** Writes [text] to the `.tmp` file and renames it over the stored file. Runs on the IO dispatcher. */
        private fun writeAtomically(text: String) {
            directory.root.mkdirs()
            try {
                tempFile.writeText(text)
                if (!tempFile.renameTo(file)) throw IOException("cannot replace $FILE_NAME")
            } catch (e: IOException) {
                tempFile.delete()
                throw e
            }
        }

        /** Drops the verdicts older than the retention; true when any was dropped. Call under [stateLock]. */
        private fun pruneExpired(now: Long): Boolean {
            val cutoff = now - RETENTION_MS
            return removeWhere { it.t < cutoff }
        }

        /** Drops the verdicts matching [predicate] with their attempts; true when any was dropped. */
        private fun removeWhere(predicate: (WireVerdict) -> Boolean): Boolean {
            val dropped = verdicts.filter(predicate)
            verdicts.removeAll(predicate)
            dropped.forEach { lastAttempt.remove(it.t) }
            return dropped.isNotEmpty()
        }

        /** Stores [verdict] in `t` order, replacing the stored one with the same `t`. Call under [stateLock]. */
        private fun upsert(verdict: WireVerdict) {
            val index = verdicts.indexOfFirst { it.t >= verdict.t }
            when {
                index < 0 -> verdicts.add(verdict)
                verdicts[index].t == verdict.t -> verdicts[index] = verdict
                else -> verdicts.add(index, verdict)
            }
        }

        /** Sends batches to [node] until nothing is due or one is refused. Runs under [sending]. */
        private suspend fun sendDue(node: String) {
            var due = takeDueBatch()
            while (due != null && send(node, due)) {
                due = takeDueBatch()
            }
        }

        /**
         * The oldest verdicts due for a send (at most one message), with their attempts marked now; `null` when none
         * is due. Drops the expired verdicts first.
         */
        private suspend fun takeDueBatch(): DueBatch? =
            stateLock.withLock {
                ensureLoaded()
                val now = clock.millis()
                if (pruneExpired(now)) persistQuietly()
                val batch = verdicts.filter { isDue(it, now) }.take(ArousalVerdictCodec.MAX_PER_MESSAGE)
                if (batch.isEmpty()) {
                    null
                } else {
                    batch.forEach { lastAttempt[it.t] = now }
                    DueBatch(generation, batch)
                }
            }

        /** Never sent, or last sent at least [RESEND_AFTER_MS] ago. */
        private fun isDue(
            verdict: WireVerdict,
            now: Long,
        ): Boolean {
            val attempted = lastAttempt[verdict.t]
            return attempted == null || now - attempted >= RESEND_AFTER_MS
        }

        /**
         * Sends [due] to [node]. A failure of any kind (except cancellation) is a refusal: the verdicts stay and are
         * tried again after [RESEND_AFTER_MS]. Returns whether the Data Layer accepted the message.
         */
        @Suppress("TooGenericExceptionCaught") // Any Data Layer failure is a refusal here, not a crash.
        private suspend fun send(
            node: String,
            due: DueBatch,
        ): Boolean {
            val accepted =
                try {
                    sender.send(node, ArousalPaths.VERDICTS, ArousalVerdictCodec.encode(due.verdicts))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            if (accepted) countAccepted(due)
            return accepted
        }

        /** Counts an accepted batch and persists the counter. Call only after the Data Layer accepted [due]. */
        private suspend fun countAccepted(due: DueBatch) {
            stateLock.withLock {
                // Cleared while the send ran: those verdicts are gone, so the counter stays at 0.
                if (due.generation == generation) {
                    sent += due.verdicts.size
                    persistQuietly()
                    sentFlow.value = sent
                }
            }
        }

        private val file: File
            get() = File(directory.root, FILE_NAME)

        private val tempFile: File
            get() = File(directory.root, FILE_NAME + TMP_SUFFIX)

        companion object {
            const val FILE_NAME: String = "verdicts.json"
            const val RETENTION_MS: Long = 24 * 60 * 60 * 1000L
            const val RESEND_AFTER_MS: Long = 60_000L
            private const val TMP_SUFFIX = ".tmp"
        }
    }

/** The file's content: the sent counter and the stored verdicts. */
@Serializable
private data class OutboxFile(
    val sent: Long = 0,
    val verdicts: List<WireVerdict> = emptyList(),
)

/** One batch taken for a send, with the [generation] it was taken in (see [VerdictOutbox.clear]). */
private class DueBatch(
    val generation: Long,
    val verdicts: List<WireVerdict>,
)

/** The phone's acks of the verdicts, on the ack filter of the listener ([AckRoute]). */
internal class VerdictAckRoute
    @Inject
    constructor(
        private val outbox: VerdictOutbox,
    ) : AckRoute {
        override val path: String = ArousalPaths.ACK

        override suspend fun onAck(payload: ByteArray): Boolean =
            ArousalVerdictCodec.decodeAck(payload)?.let { outbox.acknowledge(it) } == true
    }
