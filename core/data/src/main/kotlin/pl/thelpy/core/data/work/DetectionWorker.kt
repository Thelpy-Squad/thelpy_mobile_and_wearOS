package pl.thelpy.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import pl.thelpy.core.data.sensing.DetectionOrchestrator
import pl.thelpy.core.data.sensing.DetectionRange
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sensing.MomentDetector
import java.time.Instant
import java.util.Optional
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Detection after stored sensor batches (SPEC §11): windows → `StressDetector` → moments, with the rate limiting and
 * the P15 notification of [DetectionOrchestrator]. Local only, no network.
 *
 * Every stored batch enqueues one run (its range is persisted in the input data, so nothing is lost if the process
 * dies), but the first run of a watch flush or backlog claims the ranges of all batches stored so far
 * ([PendingDetections]) and detects over them in one pass; the runs of the claimed batches then finish at once
 * (W-005).
 */
@HiltWorker
internal class DetectionWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val orchestrator: DetectionOrchestrator,
        private val pending: PendingDetections,
    ) : CoroutineWorker(context, params) {
        /**
         * A failure ends this run without retry: its claimed ranges go back to [pending] for the next run, the next
         * stored batch runs detection over [pl.thelpy.core.data.sensing.MomentDetection.LOOKBACK] again, and moments
         * are idempotent by id.
         */
        @Suppress("TooGenericExceptionCaught") // Any failure of the local data must end the run, never crash the app.
        override suspend fun doWork(): Result {
            // No input, or an earlier run of this process already detected over this request's range.
            val claim = inputData.ownRange()?.let { pending.claim(inputData.ticket(), it) } ?: return Result.success()
            return try {
                orchestrator.run(until = claim.range.until, changedFrom = claim.range.from)
                Result.success()
            } catch (e: CancellationException) {
                pending.release(claim)
                throw e
            } catch (_: Exception) {
                pending.release(claim)
                Result.failure()
            }
        }

        private fun Data.ownRange(): DetectionRange? {
            val until = getLong(KEY_UNTIL_MILLIS, NONE)
            if (until == NONE) return null
            val from = minOf(getLong(KEY_FROM_MILLIS, until), until)
            return DetectionRange(Instant.ofEpochMilli(from), Instant.ofEpochMilli(until))
        }

        private fun Data.ticket(): PendingDetections.Ticket? {
            val generation = getString(KEY_GENERATION) ?: return null
            val seq = getLong(KEY_SEQ, NONE)
            return if (seq == NONE) null else PendingDetections.Ticket(generation, seq)
        }

        companion object {
            const val KEY_UNTIL_MILLIS: String = "untilMillis"
            const val KEY_FROM_MILLIS: String = "fromMillis"
            const val KEY_GENERATION: String = "generation"
            const val KEY_SEQ: String = "seq"
            private const val NONE = Long.MIN_VALUE

            fun input(
                range: DetectionRange,
                ticket: PendingDetections.Ticket?,
            ): Data =
                workDataOf(
                    KEY_FROM_MILLIS to range.from.toEpochMilli(),
                    KEY_UNTIL_MILLIS to range.until.toEpochMilli(),
                    KEY_GENERATION to ticket?.generation,
                    KEY_SEQ to (ticket?.seq ?: NONE),
                )
        }
    }

/**
 * Detection requests of this process that no run has claimed yet (W-005). A watch flush stores 5 batches within
 * seconds and a backlog up to 1440; each enqueues a [DetectionWorker], and the first of them to run claims every
 * pending range, so the windows are scanned once per burst instead of once per batch (each scan reads
 * `MomentDetection.LOOKBACK` of windows).
 *
 * A run whose own request was already claimed in this process does nothing. Requests of an earlier process (the
 * generation differs) always run with their own range: in-memory state never decides that work is skipped unless
 * this process has done it.
 */
@Singleton
internal class PendingDetections
    @Inject
    constructor() {
        /** Identifies this process: tickets of a previous one are never treated as claimed. */
        private val generation: String = UUID.randomUUID().toString()
        private var nextSeq = 0L
        private val pending = LinkedHashMap<Long, DetectionRange>()

        /** A request of process [generation], number [seq]. */
        data class Ticket(
            val generation: String,
            val seq: Long,
        )

        /** What one run detects over: [range] covers its own request and every request it took from the queue. */
        class Claim internal constructor(
            val range: DetectionRange,
            internal val taken: Map<Long, DetectionRange>,
        )

        /** Queues [range]; the returned ticket goes into the worker's input. */
        @Synchronized
        fun add(range: DetectionRange): Ticket {
            val seq = nextSeq++
            pending[seq] = range
            return Ticket(generation, seq)
        }

        /**
         * Takes every pending range together with [own] (the run's input), or returns `null` when [ticket] belongs to
         * this process and an earlier run already claimed it. A run without a ticket never skips.
         */
        @Synchronized
        fun claim(
            ticket: Ticket?,
            own: DetectionRange,
        ): Claim? {
            if (ticket != null && ticket.generation == generation && ticket.seq !in pending) return null
            val taken = LinkedHashMap(pending)
            pending.clear()
            return Claim(taken.values.fold(own) { acc, range -> acc.union(range) }, taken)
        }

        /** Puts the ranges of a failed or stopped run back, so the next run detects over them. */
        @Synchronized
        fun release(claim: Claim) {
            pending.putAll(claim.taken)
        }

        /** Number of requests no run has claimed yet (tests). */
        @get:Synchronized
        val size: Int get() = pending.size
    }

/**
 * Enqueues [DetectionWorker] as unique one-off work with APPEND_OR_REPLACE (SPEC §11): batches arriving during a run
 * are detected right after it, in order; a failed run does not block the next one. No constraints (local work).
 * Requests are coalesced through [PendingDetections].
 */
internal class WorkManagerDetectionRequester
    @Inject
    constructor(
        private val workManager: WorkManager,
        private val pending: PendingDetections,
        private val detector: Optional<MomentDetector>,
    ) : DetectionRequester {
        override suspend fun requestDetection(
            from: Instant,
            until: Instant,
        ) {
            // With the real watch the on-watch model creates the moments (D-104); the threshold detector stays idle.
            if (detector.orElse(MomentDetector.THRESHOLD) == MomentDetector.MODEL) return
            val range = DetectionRange(minOf(from, until), until)
            val ticket = pending.add(range)
            workManager.enqueueUniqueWork(
                WorkNames.DETECTION,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<DetectionWorker>()
                    .setInputData(DetectionWorker.input(range, ticket))
                    .addTag(WorkNames.TAG)
                    .build(),
            )
        }
    }
