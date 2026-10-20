package pl.thelpy.core.designsystem.component

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/**
 * Baselines of the T-013 components, every variant/state of SPEC §4 in one showcase per component:
 * `src/test/screenshots/<component>_{light,dark,font2x}.png`. Captures run with animations off.
 */
@RunWith(AndroidJUnit4::class)
class ActionComponentsScreenshotTest {
    /** Reduced motion: the loading spinner becomes a static arc, so the capture can idle (no infinite animation). */
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    fun thelpyButton() = capture("thelpy_button", heightDp = 1000) { ThelpyButtonShowcase(it) }

    @Test
    fun helpButton() = capture("help_button", heightDp = 360) { HelpButtonShowcase(it) }

    @Test
    fun takeToSessionButton() = capture("take_to_session_button", heightDp = 360) { TakeToSessionButtonShowcase(it) }

    @Test
    fun thelpyTopBar() = capture("thelpy_top_bar", heightDp = 900) { ThelpyTopBarShowcase(it) }

    @Test
    fun thelpyBottomBar() = capture("thelpy_bottom_bar", heightDp = 520) { ThelpyBottomBarShowcase(it) }

    @Test
    fun stepDots() = capture("step_dots", heightDp = 360) { StepDotsShowcase(it) }

    private fun capture(
        name: String,
        heightDp: Int,
        showcase: @Composable (Modifier) -> Unit,
    ) {
        captureAllVariants(name, heightDp = heightDp) {
            ThelpyTheme { showcase(Modifier.fillMaxSize()) }
        }
    }
}
