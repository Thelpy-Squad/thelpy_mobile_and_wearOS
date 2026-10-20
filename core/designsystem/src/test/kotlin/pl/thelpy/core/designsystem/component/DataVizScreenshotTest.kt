package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.testing.captureAllVariants

/** T-016 baselines: `src/test/screenshots/<sample>_{light,dark,font2x}.png` for every entry of [DataVizSamples]. */
@RunWith(AndroidJUnit4::class)
class DataVizScreenshotTest {
    @Test
    fun everyDataVizSample() {
        DataVizSamples.forEach { sample ->
            captureAllVariants(sample.name, heightDp = FRAME_HEIGHT_DP) {
                ThelpyPreviewBackdrop(Modifier.fillMaxSize()) { sample.content() }
            }
        }
    }

    private companion object {
        /** Components only need a strip of the phone frame; tall enough for font scale 2. */
        const val FRAME_HEIGHT_DP = 480
    }
}
