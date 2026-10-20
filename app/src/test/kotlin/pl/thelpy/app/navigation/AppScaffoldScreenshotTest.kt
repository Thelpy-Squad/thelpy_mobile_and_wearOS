package pl.thelpy.app.navigation

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/** T-030: app shell with the bottom bar (content is drawn by the features and screenshotted there). */
@Config(application = Application::class)
@RunWith(AndroidJUnit4::class)
internal class AppScaffoldScreenshotTest {
    @Test
    fun threeTabs_allVariants() {
        captureAllVariants("app_scaffold_three_tabs") {
            ThelpyTheme {
                AppScaffold(tabs = TopLevelTab.entries, selected = TopLevelTab.NOTES, onSelect = {}) {}
            }
        }
    }
}
