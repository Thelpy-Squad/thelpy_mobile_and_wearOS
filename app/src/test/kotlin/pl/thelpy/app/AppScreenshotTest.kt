package pl.thelpy.app

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.testing.captureAllVariants

/**
 * Sample `:app` Roborazzi test (T-008): baselines in `app/src/test/screenshots/`, verified by `verifyRoborazziMockDebug`.
 * Replace with real app-shell screenshots once ThelpyTheme and the shell exist (T-009, T-012).
 */
@RunWith(AndroidJUnit4::class)
class AppScreenshotTest {
    @Test
    fun sampleScreen_allVariants() {
        captureAllVariants("app_sample") { SampleScreen() }
    }
}

@Composable
private fun SampleScreen() {
    val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors) {
        Box(Modifier.fillMaxSize().background(colors.background), contentAlignment = Alignment.Center) {
            Text(text = "Thelpy", style = MaterialTheme.typography.displaySmall, color = colors.onBackground)
        }
    }
}
