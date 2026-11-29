package pl.thelpy.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import pl.thelpy.core.data.battery.PhoneBatteryMonitor
import pl.thelpy.core.data.notifications.Reminders
import pl.thelpy.core.data.work.WorkScheduler
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
internal class ThelpyApplication :
    Application(),
    Configuration.Provider {
    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var workScheduler: WorkScheduler

    @Inject
    lateinit var reminders: Reminders

    @Inject
    lateinit var phoneBatteryMonitor: PhoneBatteryMonitor

    /** On-demand WorkManager setup with Hilt workers (the default initializer is removed in the manifest). */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        plantLoggingTrees(isDebug = BuildConfig.DEBUG)
        workScheduler.scheduleOnAppStart()
        // Rating and task reminders follow settings, config and tasks while the process lives (T-042).
        reminders.start()
        // Arousal field test: battery changes are logged while the process lives (nothing when the test is off).
        phoneBatteryMonitor.start()
    }
}

/** Release builds plant no Timber tree, so nothing is logged (SPEC §12). Idempotent. */
internal fun plantLoggingTrees(isDebug: Boolean) {
    if (isDebug && Timber.treeCount == 0) {
        Timber.plant(Timber.DebugTree())
    }
}
