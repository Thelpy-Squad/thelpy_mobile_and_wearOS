package pl.thelpy.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.repository.ArousalTestRepository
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

/**
 * Deletes raw watch samples older than 7 days (SPEC §7.3); windows and baselines stay. With the arousal test on,
 * 30 days instead, and the test's battery readings and raw watch files (with their files on disk) older than
 * 30 days go too.
 */
@HiltWorker
internal class RetentionWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val sensorRepository: SensorRepository,
        private val arousalTest: ArousalTestRepository,
        private val clock: Clock,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val now = clock.instant()
            if (arousalTest.enabled) {
                sensorRepository.deleteRawDataBefore(now.minus(AROUSAL_TEST_RAW_DATA_RETENTION))
                arousalTest.deleteDataBefore(now.minus(AROUSAL_TEST_RAW_DATA_RETENTION))
            } else {
                sensorRepository.deleteRawDataBefore(now.minus(RAW_DATA_RETENTION))
                // The model's verdicts are kept 30 days in every build (D-104).
                arousalTest.deleteDataBefore(now.minus(AROUSAL_TEST_RAW_DATA_RETENTION))
            }
            return Result.success()
        }

        companion object {
            val RAW_DATA_RETENTION: Duration = Duration.ofDays(7)
            val AROUSAL_TEST_RAW_DATA_RETENTION: Duration = Duration.ofDays(30)
        }
    }

/**
 * Arousal field test: samples the phone battery every 15 minutes. The repository keeps changes and one reading a
 * minute.
 */
@HiltWorker
internal class BatteryLogWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val phoneBatteryLog: PhoneBatteryLog,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            phoneBatteryLog.sample()
            return Result.success()
        }
    }
