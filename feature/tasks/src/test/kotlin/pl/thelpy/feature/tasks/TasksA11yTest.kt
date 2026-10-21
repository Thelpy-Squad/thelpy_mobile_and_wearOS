package pl.thelpy.feature.tasks

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.tasks.task.TaskPreviewData
import pl.thelpy.feature.tasks.task.TaskScreen
import pl.thelpy.feature.tasks.therapy.TherapyPreviewData
import pl.thelpy.feature.tasks.therapy.TherapyScreen

/** T-081: what TalkBack announces on P21/P22, and no dead toggles after the therapy ended. */
@RunWith(AndroidJUnit4::class)
class TasksA11yTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun therapy_progressCounterIsALiveRegion_togglesEnabled() {
        composeRule.setContent { ThelpyTheme { TherapyScreen(state = TherapyPreviewData.inProgress, onEvent = {}) } }
        composeRule.onNodeWithText("Zrobione dziś: 1 z 3").assert(polite)
        composeRule.onNodeWithContentDescription("Oddech 4-7-8").assertIsEnabled()
    }

    @Test
    fun therapy_readOnly_togglesAreDisabled() {
        composeRule.setContent {
            ThelpyTheme {
                TherapyScreen(state = TherapyPreviewData.inProgress.copy(readOnly = true), onEvent = {})
            }
        }
        composeRule.onNodeWithContentDescription("Oddech 4-7-8").assertIsNotEnabled()
    }

    @Test
    fun task_doneSummaryIsOneAnnouncedItem() {
        composeRule.setContent { ThelpyTheme { TaskScreen(state = TaskPreviewData.doneToday, onEvent = {}) } }
        composeRule.onNode(hasText("Zrobione dziś") and polite).assertExists()
    }
}
