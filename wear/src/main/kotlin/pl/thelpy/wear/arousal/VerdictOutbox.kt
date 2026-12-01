package pl.thelpy.wear.arousal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.wear.di.ApplicationScope
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.link.MessageSender
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arousal field test (debug builds only): the verdicts of the model steps, kept in `verdicts.log` until the nearby
 * phone has stored them. [add] appends one JSON line and syncs it. Acks and retention prunes change memory only; the
 * log is rewritten with the live verdicts once it holds more than twice as many lines plus [COMPACT_SLACK].
 *
 * A verdict is kept for [RETENTION_MS] (24 h) from its `t`, then dropped. The phone acks by `t` ([acknowledge]) and
 * only an ack removes a verdict. A message holds at most [ArousalVerdictCodec.MAX_PER_MESSAGE] verdicts, oldest first,
 * and goes only to the nearby phone that [MessageSender] reports. A verdict is sent when it was never attempted, or
 * when its last attempt is at least its backoff old: [RESEND_AFTER_MS] after the first accepted send, doubling with
 * each further accepted send up to [MAX_RESEND_AFTER_MS]. A refused send is tried again after the current backoff,
 * which does not grow. [observeSent] counts the verdicts the Data Layer accepted since install or the last [clear],
 * kept in `verdicts-sent.txt`.
 *
 * Flash writes. A verdict line is under 230 bytes (about 190 with full-precision doubles). Worst day, phone away all
 * day: 2880 appends are about 0.66 MB of data, but each synced append dirties at least one 4 KiB block, so about
 * 11.8 MB of block writes. Retention prunes then leave one dead line per step, so with about 2880 live verdicts the
 * log is compacted about once a day (about 0.66 MB each time). Phone nearby: the live list stays short, the log is
 * compacted about every 120 appends (tiny files), and the counter is written at most once per step (about 11.8 MB of
 * blocks a day). Total at most about 24 MB a day.
 *
 * Durability: a process death can bring back a verdict acked since the last compaction, so it is sent again. The
 * phone stores verdicts insert-or-ignore by `t` and acks again, so that is harmless. A line cut short by a crash is
 * skipped on load, and the next append starts on a new line.
 *
 * All state is guarded by [stateLock]. [sending] is held while a send runs, so a second [sendPending] returns at once.
 * The compacted log and the counter go through a `.tmp` file, synced before the rename; a missing or corrupt file
 * starts empty.
 */
@Suppress("TooManyFunctions") // One operation per verdict action (add, send, ack, retention, clear), log and counter.
@Singleton
internal class VerdictOutbox
    @Inject
    constructor(
        private val directory: ArousalDirectory,
        private val sender: MessageSender,
        private val clock: Clock,
        @param:ApplicationScope private val scope: CoroutineScope,
        @param:IoDispatcher private val io: CoroutineDispatcher,
    ) : VerdictQueue {
        /** Guards the state below and every write of the files. */
        private val stateLock = Mutex()

        /** Held while a send runs. */
        private val sending = Mutex()

        /** Stored verdicts by `t`, ascending. Filled from the log on first use ([ensureLoaded]). */
        private val verdicts = mutableListOf<WireVerdict>()

        /** Send history of the stored verdicts by `t`, in memory only. */
        private val attempts = HashMap<Long, Attempt>()

        /** Lines in the log, dead ones included: [compactIfDue] compares it with the live verdicts. */
        private var logLines = 0

        /** The log ends without its newline (a torn write): the next append starts on a new line. */
        private var tornTail = false

        private var loaded = false
        private var sent = 0L
        private val sentFlow = MutableStateFlow(0L)

        /** The counter changed since it was last written. */
        private var counterDirty = false

        /** Bumped by [clear]: a send that was in flight then is not counted. */
        private var generation = 0L

        /** One listener for the phone at a time (see [watchForPhone]). */
        private val watchingForPhone = AtomicBoolean(false)

        /** Verdicts the Data Layer accepted since install or the last delete (persisted); loads the log first. */
        fun observeSent(): Flow<Long> =
            flow {
                stateLock.withLock { ensureLoaded() }
                emitAll(sentFlow)
            }

        override suspend fun add(verdict: WireVerdict) {
            stateLock.withLock {
                ensureLoaded()
                appendLine(verdict)
                upsert(verdict)
                pruneExpired(clock.millis())
                compactIfDue()
            }
        }

        override suspend fun sendPending() {
            if (!sending.tryLock()) return
            try {
                val node = sender.nearbyPhoneNode()
                if (node != null) {
                    sendDue(node)
                } else if (hasVerdicts()) {
                    watchForPhone()
                }
            } finally {
                sending.unlock()
            }
        }

        override suspend fun clear() {
            stateLock.withLock {
                loaded = true
                generation++
                verdicts.clear()
                attempts.clear()
                logLines = 0
                tornTail = false
                sent = 0
                sentFlow.value = 0
                counterDirty = false
                withContext(io) {
                    listOf(logFile, logTempFile, sentFile, sentTempFile, legacyFile).forEach { it.delete() }
                }
            }
        }

        /** The stored verdicts, oldest first. Drops the expired ones first. */
        suspend fun pending(): List<WireVerdict> =
            stateLock.withLock {
                ensureLoaded()
                if (pruneExpired(clock.millis())) compactQuietly()
                verdicts.toList()
            }

        /**
         * Removes the verdicts with these t; true when any was removed. The log keeps them until the next compaction,
         * so a restart before that can bring them back (the phone acks them again).
         */
        suspend fun acknowledge(times: List<Long>): Boolean =
            stateLock.withLock {
                ensureLoaded()
                val acked = times.toSet()
                val removed = removeWhere { it.t in acked }
                if (removed) compactQuietly()
                removed
            }

        /** Whether any verdict is stored (loads the log first). */
        private suspend fun hasVerdicts(): Boolean =
            stateLock.withLock {
                ensureLoaded()
                verdicts.isNotEmpty()
            }

        /** Loads the log and the counter once (see [readLog]). Call under [stateLock]. */
        @Suppress("RedundantSuspendModifier") // False positive: withContext suspends.
        private suspend fun ensureLoaded() {
            if (loaded) return
            val now = clock.millis()
            val (log, count) =
                withContext(io) {
                    deleteLeftovers()
                    readLog(now) to readCounter()
                }
            verdicts.clear()
            verdicts += log.verdicts
            logLines = log.lines
            tornTail = log.tornTail
            sent = count
            sentFlow.value = sent
            loaded = true
        }

        /**
         * Sends batches to [node] until nothing is due or one is refused, then writes the counter once if any was
         * accepted. Runs under [sending].
         */
        private suspend fun sendDue(node: String) {
            var due = takeDueBatch()
            while (due != null && send(node, due)) {
                due = takeDueBatch()
            }
            stateLock.withLock { persistCounterIfDirty() }
        }

        /**
         * The oldest verdicts due for a send (at most one message), with their attempts marked now; `null` when none is
         * due. Drops the expired verdicts first.
         */
        private suspend fun takeDueBatch(): DueBatch? =
            stateLock.withLock {
                ensureLoaded()
                val now = clock.millis()
                if (pruneExpired(now)) compactQuietly()
                val batch = verdicts.filter { isDue(it, now) }.take(ArousalVerdictCodec.MAX_PER_MESSAGE)
                if (batch.isEmpty()) {
                    null
                } else {
                    batch.forEach { verdict ->
                        val acceptedSends = attempts[verdict.t]?.acceptedSends ?: 0
                        attempts[verdict.t] = Attempt(lastAttempt = now, acceptedSends = acceptedSends)
                    }
                    DueBatch(generation, batch)
                }
            }

        /** Never attempted, or last attempted at least [backoffMs] ago for the accepted sends it has had. */
        private fun isDue(
            verdict: WireVerdict,
            now: Long,
        ): Boolean = attempts[verdict.t]?.let { now - it.lastAttempt >= backoffMs(it.acceptedSends) } ?: true

        /** Wait after [acceptedSends] accepted sends: [RESEND_AFTER_MS] doubling, capped at [MAX_RESEND_AFTER_MS]. */
        private fun backoffMs(acceptedSends: Int): Long {
            val doublings = acceptedSends.coerceIn(1, MAX_BACKOFF_SENDS) - 1
            return minOf(RESEND_AFTER_MS shl doublings, MAX_RESEND_AFTER_MS)
        }

        /**
         * Sends [due] to [node]. A failure of any kind (except cancellation) is a refusal: the verdicts keep their
         * attempt and are tried again after their backoff. Returns whether the Data Layer accepted the message.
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

        /** Counts an accepted message: its verdicts gain an accepted send, and the counter is marked for a write. */
        @Suppress("RedundantSuspendModifier") // False positive: Mutex.withLock suspends.
        private suspend fun countAccepted(due: DueBatch) {
            stateLock.withLock {
                // Cleared while the send ran: those verdicts are gone, so nothing is counted.
                if (due.generation != generation) return@withLock
                due.verdicts.forEach { verdict ->
                    attempts[verdict.t]?.let { attempts[verdict.t] = it.copy(acceptedSends = it.acceptedSends + 1) }
                }
                sent += due.verdicts.size
                sentFlow.value = sent
                counterDirty = true
            }
        }

        /** Writes the counter when a send counted verdicts since it was last written. Call under [stateLock]. */
        @Suppress("RedundantSuspendModifier") // False positive: withContext suspends.
        private suspend fun persistCounterIfDirty() {
            if (!counterDirty) return
            try {
                withContext(io) { replaceFile(sentFile, sentTempFile, sent.toString().encodeToByteArray()) }
                counterDirty = false
            } catch (_: IOException) {
                // The count stands in memory; the next send writes it again.
            }
        }

        /** Compacts when the log holds more than twice the live verdicts plus [COMPACT_SLACK]. Under [stateLock]. */
        private suspend fun compactIfDue() {
            if (logLines > 2 * verdicts.size + COMPACT_SLACK) compact()
        }

        /** [compactIfDue] for the paths that go on without the log: an I/O failure keeps the change in memory only. */
        private suspend fun compactQuietly() {
            try {
                compactIfDue()
            } catch (_: IOException) {
                // The in-memory state stands; the next trigger compacts again.
            }
        }

        /** Rewrites the log as the live verdicts only. Call under [stateLock]; an I/O failure propagates. */
        @Suppress("RedundantSuspendModifier") // False positive: withContext suspends.
        private suspend fun compact() {
            val text = verdicts.joinToString(separator = "") { lineOf(it) }
            withContext(io) { replaceFile(logFile, logTempFile, text.encodeToByteArray()) }
            logLines = verdicts.size
            tornTail = false
        }

        /** Appends the line of [verdict] and syncs it. A failure propagates and the line is not counted. */
        @Suppress("RedundantSuspendModifier") // False positive: withContext suspends.
        private suspend fun appendLine(verdict: WireVerdict) {
            val bytes = ((if (tornTail) "\n" else "") + lineOf(verdict)).encodeToByteArray()
            withContext(io) {
                directory.root.mkdirs()
                try {
                    FileOutputStream(logFile, true).use {
                        it.write(bytes)
                        it.fd.sync()
                    }
                } catch (e: IOException) {
                    tornTail = true // A part of the line may be on the disk.
                    throw e
                }
            }
            tornTail = false
            logLines++
        }

        /** The log line of [verdict]: its JSON and a newline. */
        private fun lineOf(verdict: WireVerdict): String =
            ArousalVerdictCodec.json.encodeToString(WireVerdict.serializer(), verdict) + "\n"

        /** Removes what an interrupted write or the first build left behind: the temp files and `verdicts.json`. */
        private fun deleteLeftovers() {
            logTempFile.delete()
            sentTempFile.delete()
            legacyFile.delete()
        }

        /**
         * The verdicts in the log: the last line per `t`, the retention-expired dropped, oldest first. Lines that do
         * not parse (a torn one after a crash) are skipped. A log that cannot be read starts empty. Runs on the IO
         * dispatcher.
         */
        private fun readLog(now: Long): LogState {
            if (!logFile.isFile) return LogState()
            return try {
                val text = logFile.readText()
                val lines = text.lines().filter { it.isNotBlank() }
                val byTime = HashMap<Long, WireVerdict>()
                lines.mapNotNull { parseLine(it) }.forEach { byTime[it.t] = it }
                LogState(
                    verdicts = byTime.values.filter { it.t >= now - RETENTION_MS }.sortedBy { it.t },
                    lines = lines.size,
                    tornTail = text.isNotEmpty() && !text.endsWith("\n"),
                )
            } catch (_: IOException) {
                LogState(tornTail = true)
            }
        }

        /** The verdict of one log line, or `null` when the line does not parse. */
        private fun parseLine(line: String): WireVerdict? =
            try {
                ArousalVerdictCodec.json.decodeFromString(WireVerdict.serializer(), line)
            } catch (_: IllegalArgumentException) {
                // SerializationException is one: a line cut short by a crash, or not a verdict.
                null
            }

        /** The counter's number, or 0 when the file is missing, unreadable or not a count. */
        private fun readCounter(): Long {
            if (!sentFile.isFile) return 0L
            return try {
                sentFile
                    .readText()
                    .trim()
                    .toLongOrNull()
                    ?.takeIf { it >= 0 } ?: 0L
            } catch (_: IOException) {
                0L
            }
        }

        /**
         * Writes [bytes] to [temp], syncs them to disk and renames it over [target]. A failure deletes the temp file
         * and throws. Runs on the IO dispatcher.
         */
        private fun replaceFile(
            target: File,
            temp: File,
            bytes: ByteArray,
        ) {
            directory.root.mkdirs()
            try {
                FileOutputStream(temp).use {
                    it.write(bytes)
                    it.fd.sync()
                }
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (e: IOException) {
                temp.delete()
                throw e
            }
        }

        /**
         * Listens (once at a time) for a nearby phone to become reachable, then sends what waits. The listener is only
         * registered while verdicts wait for the phone; nothing polls.
         */
        @Suppress("TooGenericExceptionCaught") // Any failure of the listener is "not back"; the next send looks again.
        private fun watchForPhone() {
            if (!watchingForPhone.compareAndSet(false, true)) return
            scope.launch {
                val back =
                    try {
                        sender.phoneReachability().firstOrNull { reachable -> reachable } == true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    } finally {
                        watchingForPhone.set(false)
                    }
                if (back) sendPending()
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
            dropped.forEach { attempts.remove(it.t) }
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

        private val logFile: File
            get() = File(directory.root, FILE_NAME)

        private val logTempFile: File
            get() = File(directory.root, FILE_NAME + TMP_SUFFIX)

        private val sentFile: File
            get() = File(directory.root, SENT_FILE_NAME)

        private val sentTempFile: File
            get() = File(directory.root, SENT_FILE_NAME + TMP_SUFFIX)

        private val legacyFile: File
            get() = File(directory.root, LEGACY_FILE_NAME)

        companion object {
            /** The verdict log: one JSON line per verdict (see the class KDoc). */
            const val FILE_NAME: String = "verdicts.log"

            /** The sent counter: its decimal count. */
            const val SENT_FILE_NAME: String = "verdicts-sent.txt"

            /** The file of the first build, deleted on load and on clear, never read. */
            const val LEGACY_FILE_NAME: String = "verdicts.json"
            const val RETENTION_MS: Long = 24 * 60 * 60 * 1000L
            const val RESEND_AFTER_MS: Long = 60_000L
            const val MAX_RESEND_AFTER_MS: Long = 600_000L

            /** Lines the log may hold beyond twice the live verdicts before it is compacted. */
            const val COMPACT_SLACK: Int = 120
            private const val MAX_BACKOFF_SENDS = 10
            private const val TMP_SUFFIX = ".tmp"
        }
    }

/** A verdict's send history: when it was last attempted and how many accepted messages carried it. */
private data class Attempt(
    val lastAttempt: Long,
    val acceptedSends: Int = 0,
)

/** What the log holds on load: its live verdicts, its line count and whether it ends in a torn line. */
private class LogState(
    val verdicts: List<WireVerdict> = emptyList(),
    val lines: Int = 0,
    val tornTail: Boolean = false,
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
