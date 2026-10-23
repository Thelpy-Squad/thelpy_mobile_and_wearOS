package pl.thelpy.wear.moment

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Haptic feedback of the watch; a fake in tests. */
internal interface Haptics {
    /** One short tick: "done" (a moment was marked). Never a pattern that could read as an alarm. */
    fun confirm()
}

/** [Haptics] through the system vibrator (`android.permission.VIBRATE`); silent on a device without one. */
internal class VibratorHaptics
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : Haptics {
        override fun confirm() {
            val vibrator = vibrator()?.takeIf { it.hasVibrator() } ?: return
            vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        }

        private fun vibrator(): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                context.getSystemService(Vibrator::class.java)
            }
    }
