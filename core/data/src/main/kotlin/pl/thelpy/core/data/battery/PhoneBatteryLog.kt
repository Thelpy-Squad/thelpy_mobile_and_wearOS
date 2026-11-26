package pl.thelpy.core.data.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.repository.ArousalTestRepository
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Starts the phone battery log (arousal test). `ThelpyApplication` calls [start] once per process. */
public interface PhoneBatteryMonitor {
    /** Registers the battery-change receiver once per process. Nothing happens while the arousal test is off. */
    public fun start()
}

/**
 * Arousal field test: samples the phone battery from three places: every stored watch batch (`SensorRepository`), a
 * receiver for battery changes while the process lives ([start]) and a 15-minute job (`BatteryLogWorker`). The
 * repository keeps a reading when the level or the charging state changed, and at most one a minute otherwise.
 */
@Singleton
internal class PhoneBatteryLog
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val arousalTest: ArousalTestRepository,
        @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : PhoneBatteryMonitor {
        private val started = AtomicBoolean(false)
        private val scope by lazy { CoroutineScope(SupervisorJob() + defaultDispatcher) }

        private val changes =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    scope.launch { appResultOf { sample() } }
                }
            }

        override fun start() {
            if (!arousalTest.enabled || started.getAndSet(true)) return
            ContextCompat.registerReceiver(
                context,
                changes,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }

        /**
         * The current level and charging state from the sticky battery broadcast. The repository stores it when its
         * rule allows.
         */
        suspend fun sample() {
            if (!arousalTest.enabled) return
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
            readingOf(battery)?.let { (level, charging) -> arousalTest.recordBattery(level, charging) }
        }

        /** Level in percent and charging state of a battery broadcast; `null` when it carries no valid level. */
        private fun readingOf(battery: Intent): Pair<Int, Boolean>? {
            val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0 || level > scale) return null
            val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val charging =
                status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL ||
                    plugged != 0
            return (level * PERCENT / scale) to charging
        }

        private companion object {
            const val PERCENT = 100
        }
    }
