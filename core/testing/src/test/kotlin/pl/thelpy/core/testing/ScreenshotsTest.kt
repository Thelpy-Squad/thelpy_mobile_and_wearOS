package pl.thelpy.core.testing

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Sample Roborazzi test (T-008). Baselines: `core/testing/src/test/screenshots/sample_card_*.png`. */
@RunWith(AndroidJUnit4::class)
class ScreenshotsTest {
    @Test
    fun sampleCard_allVariants() {
        captureAllVariants("sample_card") { SampleCard() }
    }

    @Test
    fun filePath_usesOutputDirAndVariantSuffix() {
        val path = Screenshots.filePath("x", ScreenshotVariant.Font2x)

        assertEquals(File(Screenshots.outputDir, "x_font2x.png").path, path)
        assertThrows(IllegalArgumentException::class.java) { Screenshots.filePath("a/b", ScreenshotVariant.Light) }
    }
}

/** Uses `isSystemInDarkTheme()` like ThelpyTheme will, so the dark variant must render dark. */
@Composable
private fun SampleCard() {
    val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors) {
        Column(
            modifier = Modifier.fillMaxSize().background(colors.background).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(96.dp).background(colors.primary, RoundedCornerShape(16.dp)))
            Text(text = "Przykład", style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
        }
    }
}
