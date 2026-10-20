package pl.thelpy.app.lock

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/** T-071: lock screen, one screenshot set (light, dark, font 2x) per state. */
@RunWith(AndroidJUnit4::class)
internal class AppLockScreenScreenshotTest {
    @Test
    fun waiting() = capture(LockStatus.WAITING)

    @Test
    fun canceled() = capture(LockStatus.CANCELED)

    @Test
    fun lockedOut() = capture(LockStatus.LOCKED_OUT)

    @Test
    fun lockedOutPermanent() = capture(LockStatus.LOCKED_OUT_PERMANENT)

    @Test
    fun failed() = capture(LockStatus.FAILED)

    private fun capture(status: LockStatus) {
        captureAllVariants("app_lock_${status.name.lowercase()}") {
            ThelpyTheme { AppLockScreen(state = AppLockUiState.Locked(status), onEvent = {}) }
        }
    }
}
