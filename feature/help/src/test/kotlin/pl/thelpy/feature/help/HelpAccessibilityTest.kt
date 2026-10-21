package pl.thelpy.feature.help

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.testing.fakes.repository.TestData

/** T-081 for P28: every state at font scale 1 and 2; call buttons name the number they dial. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h3000dp")
class HelpAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val states =
        mapOf(
            "from config" to HelpUiState.Content(TestData.helplines),
            "offline" to HelpUiState.Content(HelpPreviewData.bundled),
            "error" to HelpUiState.Error,
        )

    @Test
    fun everyStateIsAccessible() = checkAllStates(fontScale = 1f)

    @Test
    fun everyStateIsAccessibleAtFontScale2() = checkAllStates(fontScale = LARGE_FONT_SCALE)

    @Test
    fun titleIsAHeadingAndCallButtonsNameTheirNumber() {
        ScreenSwitcher(composeRule, fontScale = 1f).show {
            HelpScreen(state = HelpUiState.Content(HelpPreviewData.bundled), onEvent = {})
        }

        composeRule.onNode(hasText("Pomoc w kryzysie") and isHeading).assertExists()
        HelpPreviewData.bundled.forEach { helpline ->
            composeRule
                .onNode(hasContentDescription("Zadzwoń pod numer ${helpline.number}"))
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertHasClickAction()
        }
    }

    @Test
    fun errorStillOffersTheEmergencyNumber() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { HelpScreen(state = HelpUiState.Error, onEvent = {}) }

        composeRule.onNode(hasContentDescription("Zadzwoń pod numer 112")).assertHasClickAction()
    }

    private fun checkAllStates(fontScale: Float) {
        val switcher = ScreenSwitcher(composeRule, fontScale)
        states.forEach { (name, state) ->
            switcher.show { HelpScreen(state = state, onEvent = {}) }
            composeRule.assertScreenAccessible("$name @ $fontScale")
        }
    }
}
