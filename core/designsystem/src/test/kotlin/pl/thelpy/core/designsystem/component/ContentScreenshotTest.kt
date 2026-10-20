package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.testing.captureAllVariants

/** T-015 baselines: `src/test/screenshots/<state>_{light,dark,font2x}.png` for every entry of [ContentSamples]. */
@RunWith(AndroidJUnit4::class)
class ContentScreenshotTest {
    @Test
    fun everyContentComponentState() {
        ContentSamples.forEach { sample ->
            captureAllVariants(sample.name) {
                ThelpyPreviewBackdrop(Modifier.fillMaxSize()) { sample.content() }
            }
        }
    }
}
