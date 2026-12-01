package pl.thelpy.core.designsystem.component

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** T-072: `FLAG_SECURE` follows the private screens in the composition (SPEC §12). */
@RunWith(AndroidJUnit4::class)
class SecureScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun isSecure(): Boolean =
        composeRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test
    fun flagIsSetWhileAPrivateScreenIsShown_andClearedAfterTheLastOneLeaves() {
        var privateScreens by mutableIntStateOf(0)
        composeRule.setContent {
            repeat(privateScreens) { SecureScreen() }
        }
        composeRule.waitForIdle()
        assertFalse(isSecure())

        privateScreens = 1
        composeRule.waitForIdle()
        assertTrue(isSecure())

        // Navigation overlap: the next private screen enters before the previous one leaves.
        privateScreens = 2
        composeRule.waitForIdle()
        privateScreens = 1
        composeRule.waitForIdle()
        assertTrue(isSecure())

        privateScreens = 0
        composeRule.waitForIdle()
        assertFalse(isSecure())
    }

    /** D-103: only the demo build provides `false`; the default keeps every private screen secure. */
    @Test
    fun demoBuildCanTurnTheFlagOff() {
        composeRule.setContent {
            CompositionLocalProvider(LocalSecureScreens provides false) { SecureScreen() }
        }
        composeRule.waitForIdle()

        assertFalse(isSecure())
    }
}
