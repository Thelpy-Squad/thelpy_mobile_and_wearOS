package pl.thelpy.wear.raw

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Battery state read when a raw minute closes: [percent] 0..100, [charging] when plugged in or full. */
internal data class BatteryState(
    val percent: Int,
    val charging: Boolean,
)

/** The watch's battery (arousal test). `null` when the platform reports none: that minute gets no `bat` row. */
internal fun interface BatteryLevelSource {
    fun read(): BatteryState?
}

/** Real battery: the sticky `ACTION_BATTERY_CHANGED` intent, so no receiver is registered. */
internal class SystemBatteryLevelSource
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : BatteryLevelSource {
        override fun read(): BatteryState? {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (intent == null || level < 0 || scale <= 0) return null
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val charging =
                status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL ||
                    plugged != 0
            return BatteryState(percent = level * 100 / scale, charging = charging)
        }
    }
