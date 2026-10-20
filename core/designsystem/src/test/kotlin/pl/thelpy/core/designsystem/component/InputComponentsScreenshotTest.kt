package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/**
 * Baselines of the T-014 components, every state of SPEC §4 in one showcase per component:
 * `src/test/screenshots/<component>_{light,dark,font2x}.png`.
 */
@RunWith(AndroidJUnit4::class)
class InputComponentsScreenshotTest {
    @Test
    fun emotionChip() = capture("emotion_chip", heightDp = 500) { EmotionChipShowcase(it) }

    @Test
    fun emotionGroup() = capture("emotion_group", heightDp = 1000) { EmotionGroupShowcase(it) }

    @Test
    fun faceScale() = capture("face_scale", heightDp = 800) { FaceScaleShowcase(it) }

    @Test
    fun codeInput() = capture("code_input", heightDp = 800) { CodeInputShowcase(it) }

    @Test
    fun toggleRow() = capture("toggle_row", heightDp = 800) { ToggleRowShowcase(it) }

    @Test
    fun noteSection() = capture("note_section", heightDp = 1250) { NoteSectionShowcase(it) }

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
