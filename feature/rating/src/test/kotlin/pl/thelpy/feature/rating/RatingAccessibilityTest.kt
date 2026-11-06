package pl.thelpy.feature.rating

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.component.EmotionGroupLayout
import pl.thelpy.feature.rating.history.RatingHistoryPreviewData
import pl.thelpy.feature.rating.history.RatingHistoryScreen
import pl.thelpy.feature.rating.history.RatingHistoryUiState

/** T-081 for P11–P14: every state at font scale 1 and 2, plus the semantics fixed in the accessibility pass. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h3000dp")
class RatingAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
    private val selected = RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings)

    private val states: Map<String, @Composable () -> Unit> =
        mapOf(
            "P11 none" to { Feelings(RatingPreviewData.content()) },
            "P11 selected" to { Feelings(selected) },
            "P11 wrap" to { Feelings(selected, EmotionGroupLayout.Wrap) },
            "P11 read only" to { Feelings(selected.copy(readOnly = true)) },
            "P12 none" to { Face(selected) },
            "P12 selected" to { Face(selected.copy(face = 4)) },
            "P12 saving" to { Face(selected.copy(face = 4, saving = true)) },
            "P13" to { Saved(selected.copy(face = 4)) },
            "P13 take to session" to {
                Saved(selected.copy(face = 4, notesEnabled = true, feelingsInNote = RatingPreviewData.threeFeelings))
            },
            "P14 loading" to { History(RatingHistoryUiState.Loading) },
            "P14 week" to { History(RatingHistoryPreviewData.week()) },
            "P14 month" to { History(RatingHistoryPreviewData.month()) },
            "P14 little data" to { History(RatingHistoryPreviewData.littleData()) },
        )

    @Test
    fun everyStateIsAccessible() = checkAllStates(fontScale = 1f)

    @Test
    fun everyStateIsAccessibleAtFontScale2() = checkAllStates(fontScale = LARGE_FONT_SCALE)

    @Test
    fun faceStepReadsTheChosenFeelingsAsOneLineNotAsCheckboxes() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { Face(selected) }

        composeRule.onAllNodes(checkbox).assertCountEquals(0)
        composeRule.onNode(hasContentDescription("Wybrane uczucia: Spokój, Niepokój, Zmęczenie")).assertExists()
        composeRule.onNodeWithText("Zmień uczucia").assertHasClickAction()
        composeRule.onNode(hasText("Jak oceniasz cały dzień?") and isHeading).assertExists()
    }

    @Test
    fun savedScreenHasHeadingsForTheMessageAndTheWeek() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { Saved(selected.copy(face = 4)) }

        composeRule.onNode(hasText("Zapisano ocenę na dziś") and isHeading).assertExists()
        composeRule.onNode(hasText("Ostatnie 7 dni") and isHeading).assertExists()
    }

    @Test
    fun historyCountsDaysWithPolishPlurals() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { History(RatingHistoryPreviewData.month()) }

        composeRule.onAllNodes(hasText("dnia", substring = true)).assertCountEquals(0)
        composeRule.onNode(hasText("Zmęczenie") and hasText("14 dni")).assertExists()
    }

    private fun checkAllStates(fontScale: Float) {
        val switcher = ScreenSwitcher(composeRule, fontScale)
        states.forEach { (name, content) ->
            switcher.show(content)
            composeRule.assertScreenAccessible("$name @ $fontScale")
        }
    }

    @Composable
    private fun Feelings(
        state: RatingUiState,
        layout: EmotionGroupLayout = EmotionGroupLayout.Rows,
    ) {
        FeelingsScreen(
            state = state,
            onEvent = {},
            onNext = {},
            onBack = {},
            onHelp = {},
            onProfile = {},
            layout = layout,
        )
    }

    @Composable
    private fun Face(state: RatingUiState) {
        FaceScreen(state = state, onEvent = {}, onBack = {}, onHelp = {}, onProfile = {})
    }

    @Composable
    private fun Saved(state: RatingUiState) {
        SavedScreen(state = state, onEvent = {}, onBackToToday = {}, onOpenHistory = {}, onHelp = {}, onProfile = {})
    }

    @Composable
    private fun History(state: RatingHistoryUiState) {
        RatingHistoryScreen(state = state, onEvent = {}, onBack = {}, onHelp = {}, onProfile = {})
    }
}
