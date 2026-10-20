package pl.thelpy.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.data.sync.MomentStatsUploader
import pl.thelpy.core.data.sync.TaskCompletionUploader
import pl.thelpy.core.datastore.SessionStore
import java.time.Clock
import java.time.Duration
import androidx.work.ListenableWorker.Result as WorkResult

/*
 * Background work (SPEC §11). Every worker is idempotent; WorkManager retries with exponential backoff.
 * Without a linked session there is nothing to talk to the server about, so network workers succeed without work
 * (the outbox is kept and uploaded after the next link / app start).
 */

/** Retry on failures that may go away (offline, `5xx`, `429`); a rejected session is not retried. */
internal fun Result<*>.toWorkResult(): WorkResult =
    when (exceptionOrNull()) {
        null -> WorkResult.success()
        is AppError.Unauthorized -> WorkResult.failure()
        else -> WorkResult.retry()
    }

/** `GET /patient/config` and `GET /patient/tasks` into Room: periodic 6 h and on app start. */
@HiltWorker
internal class ConfigRefreshWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val sessionStore: SessionStore,
        private val configRepository: ConfigRepository,
        private val taskRepository: TaskRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (sessionStore.session.first() == null) return Result.success()
            val config = configRepository.refresh()
            return (if (config.isFailure) config else taskRepository.refresh()).toWorkResult()
        }
    }

/** Uploads the outbox: task completions and moment bucket counts (the only data that leaves the phone). */
@HiltWorker
internal class SyncWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val sessionStore: SessionStore,
        private val taskCompletionUploader: TaskCompletionUploader,
        private val momentStatsUploader: MomentStatsUploader,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (sessionStore.session.first() == null) return Result.success()
            // Both uploaders run even if the first one fails, so one blocked kind does not hold back the other.
            val completions = taskCompletionUploader.upload()
            val buckets = momentStatsUploader.upload()
            return listOf(completions, buckets).firstOrNull { it.isFailure }?.toWorkResult() ?: Result.success()
        }
    }

/** Deletes raw watch samples older than 7 days (SPEC §7.3); windows and baselines stay. */
@HiltWorker
internal class RetentionWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val sensorRepository: SensorRepository,
        private val clock: Clock,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            sensorRepository.deleteRawDataBefore(clock.instant().minus(RAW_DATA_RETENTION))
            return Result.success()
        }

        companion object {
            val RAW_DATA_RETENTION: Duration = Duration.ofDays(7)
        }
    }
