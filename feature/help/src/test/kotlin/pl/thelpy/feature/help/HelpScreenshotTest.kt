package pl.thelpy.feature.help

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.core.testing.captureLight
import pl.thelpy.core.testing.fakes.repository.TestData

/** SPEC §5.2 P28 states: `src/test/screenshots/help_<state>_<variant>.png`. */
@RunWith(AndroidJUnit4::class)
class HelpScreenshotTest {
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    /** Helplines from the cached config (persona P-27): light, dark, font scale 2. */
    @Test
    fun fromConfig() = captureAllVariants("help") { Help(HelpUiState.Content(TestData.helplines)) }

    /** Offline without a cached config: the bundled SPEC §9.4 list. */
    @Test
    fun offline() = captureAllVariants("help_offline") { Help(HelpUiState.Content(HelpPreviewData.bundled)) }

    /** The list could not be read: 112 only. */
    @Test
    fun error() = captureLight("help_error") { Help(HelpUiState.Error) }

    @Composable
    private fun Help(state: HelpUiState) {
        ThelpyTheme { HelpScreen(state = state, onEvent = {}) }
    }
}
