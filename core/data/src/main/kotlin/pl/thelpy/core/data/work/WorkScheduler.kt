package pl.thelpy.core.data.work

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.LocalDataEraser
import pl.thelpy.core.data.sync.SyncRequester
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/** Schedules the background work of SPEC §11. Called by `ThelpyApplication` on start. */
public interface WorkScheduler {
    /**
     * Periodic config refresh (6 h), retention and baseline (24 h, device idle), plus one config refresh and one
     * outbox sync now.
     */
    public fun scheduleOnAppStart()

    /** Uploads the outbox as soon as a network is available (after every outbox write). */
    public fun requestSync()

    /** Cancels every scheduled job (delete-all). */
    public fun cancelAll()
}

@Singleton
internal class WorkManagerScheduler
    @Inject
    constructor(
        private val workManager: WorkManager,
        private val arousalTest: ArousalTestRepository,
    ) : WorkScheduler,
        SyncRequester,
        LocalDataEraser {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        override fun scheduleOnAppStart() {
            workManager.enqueueUniquePeriodicWork(
                WorkNames.CONFIG_REFRESH_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<ConfigRefreshWorker>(CONFIG_REFRESH_INTERVAL)
                    .setConstraints(online)
                    .addTag(WorkNames.TAG)
                    .build(),
            )
            workManager.enqueueUniquePeriodicWork(
                WorkNames.RETENTION_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RetentionWorker>(RETENTION_INTERVAL)
                    .setConstraints(Constraints.Builder().setRequiresDeviceIdle(true).build())
                    .addTag(WorkNames.TAG)
                    .build(),
            )
            if (arousalTest.enabled) {
                workManager.enqueueUniquePeriodicWork(
                    WorkNames.BATTERY_LOG_PERIODIC,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<BatteryLogWorker>(BATTERY_LOG_INTERVAL)
                        .addTag(WorkNames.TAG)
                        .build(),
                )
            }
            // Nightly in practice (device idle): learning period end and baseline (T-066). Local only, no network.
            workManager.enqueueUniquePeriodicWork(
                WorkNames.BASELINE_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BaselineWorker>(BASELINE_INTERVAL)
                    .setConstraints(Constraints.Builder().setRequiresDeviceIdle(true).build())
                    .addTag(WorkNames.TAG)
                    .build(),
            )
            // Not expedited: on API 30 expedited work needs a foreground notification.
            workManager.enqueueUniqueWork(
                WorkNames.CONFIG_REFRESH_NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ConfigRefreshWorker>()
                    .setConstraints(online)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY)
                    .addTag(WorkNames.TAG)
                    .build(),
            )
            requestSync()
        }

        /** APPEND_OR_REPLACE: rows written while a sync runs are picked up by the appended run. */
        override fun requestSync() {
            workManager.enqueueUniqueWork(
                WorkNames.SYNC,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(online)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY)
                    .addTag(WorkNames.TAG)
                    .build(),
            )
        }

        override fun cancelAll() {
            workManager.cancelAllWorkByTag(WorkNames.TAG)
        }

        override suspend fun erase() {
            cancelAll()
        }

        private companion object {
            val CONFIG_REFRESH_INTERVAL: Duration = Duration.ofHours(6)
            val RETENTION_INTERVAL: Duration = Duration.ofHours(24)
            val BASELINE_INTERVAL: Duration = Duration.ofHours(24)
            val BACKOFF_DELAY: Duration = Duration.ofSeconds(30)
            val BATTERY_LOG_INTERVAL: Duration = Duration.ofMinutes(15)
        }
    }

/** Unique work names (stable: WorkManager persists them across app versions). */
public object WorkNames {
    public const val TAG: String = "thelpy"
    public const val CONFIG_REFRESH_PERIODIC: String = "config-refresh-periodic"
    public const val CONFIG_REFRESH_NOW: String = "config-refresh-now"
    public const val SYNC: String = "sync"
    public const val RETENTION_PERIODIC: String = "retention-periodic"
    public const val BASELINE_PERIODIC: String = "baseline-periodic"
    public const val DETECTION: String = "detection"
    public const val BATTERY_LOG_PERIODIC: String = "battery-log-periodic"
}
