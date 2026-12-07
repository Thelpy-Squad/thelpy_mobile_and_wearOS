package pl.thelpy.app.debug

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.debug.catalog.CatalogEntryScreen
import pl.thelpy.app.debug.catalog.CatalogScreen
import pl.thelpy.core.designsystem.catalog.ThelpyCatalog
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.Screenshots
import pl.thelpy.core.testing.captureDark
import pl.thelpy.core.testing.captureLight
import java.io.File

/**
 * T-017/T-028 baselines in `app/src/test/screenshots/`: the debug menu (mock and remote flavor), the whole catalog list
 * (tall frame), one component page, light and dark, and the clear-data confirmation over the menu. The component
 * showcases themselves have their baselines in `:core:designsystem`.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class DebugCatalogScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    /** Polish qualifier: the plurals of the menu (deliveries "5 plików") render their Polish forms. */
    @Test
    @Config(qualifiers = "pl")
    fun debugMenu() {
        capture("debug_menu", heightDp = MENU_HEIGHT_DP) {
            DebugMenuScreen(state = sampleDebugMenuState(), onEvent = {}, onOpenCatalog = {})
        }
    }

    /** The "Model" section alone, with the Polish plurals of its counts; the menu baselines show it in place. */
    @Test
    @Config(qualifiers = "pl")
    fun debugMenuModel() {
        capture("debug_menu_model", heightDp = MODEL_HEIGHT_DP) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(ThelpyTheme.colors.background)
                        .padding(ThelpyTheme.spacing.screenHorizontal),
            ) {
                ModelSection(sampleModelSection(), onEvent = {}, onOpenDayChart = {})
            }
        }
    }

    @Test
    @Config(qualifiers = "pl")
    fun debugMenuRemote() {
        capture("debug_menu_remote") {
            DebugMenuScreen(state = sampleDebugMenuState(remote = true), onEvent = {}, onOpenCatalog = {})
        }
    }

    @Test
    fun catalog() {
        capture("debug_catalog", heightDp = CATALOG_HEIGHT_DP) { CatalogScreen(onOpenEntry = {}, onBack = {}) }
    }

    @Test
    fun catalogEntry() {
        val entry = requireNotNull(ThelpyCatalog.entry("widget_card"))
        capture("debug_catalog_widget_card", heightDp = ENTRY_HEIGHT_DP) {
            CatalogEntryScreen(entry = entry, onBack = {})
        }
    }

    /** The dialog opens in its own window, which `captureRoboImage` does not record: the whole screen is captured. */
    @Test
    @Config(qualifiers = "pl-w412dp-h915dp")
    fun debugMenuClearDialog() {
        captureClearDialog("debug_menu_clear_dialog_light")
    }

    @Test
    @Config(qualifiers = "pl-w412dp-h915dp-night")
    fun debugMenuClearDialogDark() {
        captureClearDialog("debug_menu_clear_dialog_dark")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureClearDialog(name: String) {
        composeRule.setContent {
            ThelpyTheme {
                DebugMenuScreen(
                    state = sampleDebugMenuState().copy(confirmation = DebugConfirmation.ClearData),
                    onEvent = {},
                    onOpenCatalog = {},
                )
            }
        }
        // The confirm button stays disabled until the arm delay has passed: capture it enabled, as a tester sees it.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("Usuń wszystko") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(File(Screenshots.outputDir, "$name.png").path)
    }

    private fun capture(
        name: String,
        heightDp: Int = PHONE_HEIGHT_DP,
        content: @Composable () -> Unit,
    ) {
        captureLight(name, heightDp = heightDp) { ThelpyTheme { content() } }
        captureDark(name, heightDp = heightDp) { ThelpyTheme { content() } }
    }

    private companion object {
        const val PHONE_HEIGHT_DP = 915

        /** The whole mock-flavor menu in one image (with the "Dane z zegarka" and "Model" sections). */
        const val MENU_HEIGHT_DP = 2600

        /** The Model section alone: switches, counts, newest verdict and the signal list. */
        const val MODEL_HEIGHT_DP = 1300

        /** Tall enough for the whole list, so one image documents every entry. */
        const val CATALOG_HEIGHT_DP = 2400

        const val ENTRY_HEIGHT_DP = 1100
    }
}
