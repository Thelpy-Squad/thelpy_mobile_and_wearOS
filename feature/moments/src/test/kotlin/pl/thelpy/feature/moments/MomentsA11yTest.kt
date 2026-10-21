package pl.thelpy.feature.moments

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.moments.list.MomentListPreviewData
import pl.thelpy.feature.moments.list.MomentListScreen
import pl.thelpy.feature.moments.settings.MomentSettingsPreviewData
import pl.thelpy.feature.moments.settings.MomentSettingsScreen

/** T-081: TalkBack semantics and touch targets of P17 and P19. */
@RunWith(AndroidJUnit4::class)
class MomentsA11yTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun promptLimit_segmentsAreRadioButtons_onlyTheChosenOneSelected_48dpTargets() {
        composeRule.setContent {
            ThelpyTheme {
                MomentSettingsScreen(
                    state = MomentSettingsPreviewData.default,
                    onEvent = {},
                    onBack = {},
                    onOpenHelp = {},
                    onOpenProfile = {},
                )
            }
        }
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        composeRule.onNode(hasText("3") and radio and isSelected()).assertTouchTargetAtLeast48dp()
        (0..5).filter { it != 3 }.forEach { option ->
            composeRule.onNode(hasText(option.toString()) and radio and isNotSelected()).assertTouchTargetAtLeast48dp()
        }
        composeRule.onNode(hasText("Pytania w ciągu dnia") and isHeading()).assertExists()
    }

    @Test
    fun momentList_settingsIconIsLabelled_dayHeadersAreHeadings() {
        composeRule.setContent {
            ThelpyTheme {
                MomentListScreen(state = MomentListPreviewData.list, onEvent = {}, onOpenSettings = {})
            }
        }
        composeRule
            .onNodeWithContentDescription("Ustawienia momentów")
            .assertHasClickAction()
            .assertTouchTargetAtLeast48dp()
        composeRule.onNode(hasText("Wczoraj") and isHeading()).assertExists()
    }

    private fun SemanticsNodeInteraction.assertTouchTargetAtLeast48dp(): SemanticsNodeInteraction {
        val node = fetchSemanticsNode()
        val minPx = with(node.layoutInfo.density) { 48.dp.toPx() }
        val bounds = node.touchBoundsInRoot
        assertTrue(
            "touch target ${bounds.width} x ${bounds.height} px < 48 dp",
            bounds.width >= minPx && bounds.height >= minPx,
        )
        return this
    }
}
