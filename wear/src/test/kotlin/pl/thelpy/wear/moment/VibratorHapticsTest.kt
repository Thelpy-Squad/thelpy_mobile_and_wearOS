package pl.thelpy.wear.moment

import android.content.Context
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** W-008: the confirmation haptic is one predefined short tick on the default vibrator. */
@RunWith(AndroidJUnit4::class)
internal class VibratorHapticsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun confirmVibratesOnceWithAShortTick() {
        val vibrator = checkNotNull(context.getSystemService(VibratorManager::class.java)).defaultVibrator
        assertFalse(shadowOf(vibrator).isVibrating)

        VibratorHaptics(context).confirm()

        assertTrue(shadowOf(vibrator).isVibrating)
    }
}
