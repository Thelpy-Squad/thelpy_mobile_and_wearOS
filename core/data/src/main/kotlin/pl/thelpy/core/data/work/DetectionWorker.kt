package pl.thelpy.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import pl.thelpy.core.data.sensing.DetectionOrchestrator
import pl.thelpy.core.data.sensing.DetectionRequester
import java.time.Instant
import javax.inject.Inject

/**
 * Detection after a stored sensor batch (SPEC §11): windows → `StressDetector` → moments, with the rate limiting and
 * the P15 notification of [DetectionOrchestrator]. Local only, no network.
 */
@HiltWorker
internal class DetectionWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val orchestrator: DetectionOrchestrator,
    ) : CoroutineWorker(context, params) {
        /**
         * A failure ends this run without retry: the next stored batch runs detection over the same range again
         * (`MomentDetection.LOOKBACK`), and moments are idempotent by id.
         */
        @Suppress("TooGenericExceptionCaught") // Any failure of the local data must end the run, never crash the app.
        override suspend fun doWork(): Result {
            val until = inputData.getLong(KEY_UNTIL_MILLIS, NONE)
            if (until == NONE) return Result.success()
            return try {
                orchestrator.run(Instant.ofEpochMilli(until))
                Result.success()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.failure()
            }
        }

        companion object {
            const val KEY_UNTIL_MILLIS: String = "untilMillis"
            private const val NONE = Long.MIN_VALUE
        }
    }

/**
 * Enqueues [DetectionWorker] as unique one-off work with APPEND_OR_REPLACE (SPEC §11): batches arriving during a run
 * are detected right after it, in order; a failed run does not block the next one. No constraints (local work).
 */
internal class WorkManagerDetectionRequester
    @Inject
    constructor(
        private val workManager: WorkManager,
    ) : DetectionRequester {
        override suspend fun requestDetection(until: Instant) {
            workManager.enqueueUniqueWork(
                WorkNames.DETECTION,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<DetectionWorker>()
                    .setInputData(workDataOf(DetectionWorker.KEY_UNTIL_MILLIS to until.toEpochMilli()))
                    .addTag(WorkNames.TAG)
                    .build(),
            )
        }
    }
