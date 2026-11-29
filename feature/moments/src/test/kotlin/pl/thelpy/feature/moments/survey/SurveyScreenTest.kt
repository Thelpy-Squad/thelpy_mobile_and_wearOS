package pl.thelpy.feature.moments.survey

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import java.time.Instant

/** The random survey (arousal field test): the sliders are set by touch, and "Zapisz" stores them. */
@RunWith(AndroidJUnit4::class)
class SurveyScreenTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val arousalTest = FakeArousalTestRepository()

    @Test
    fun emptySurvey_saveStaysDisabledUntilBothSlidersAreTouched() {
        val viewModel = viewModelWithUnansweredSurvey()
        composeRule.setContent { SurveyHost(viewModel) }

        composeRule.onNodeWithContentDescription(AROUSAL_TITLE).assert(notSetDescription())
        composeRule.onNodeWithContentDescription(VALENCE_TITLE).assert(notSetDescription())
        composeRule.onNodeWithText(SAVE).assertIsNotEnabled()

        composeRule.onNodeWithContentDescription(AROUSAL_TITLE).performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(SAVE).assertIsNotEnabled()

        composeRule.onNodeWithContentDescription(VALENCE_TITLE).performTouchInput { swipe(center, centerRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(SAVE).assertIsEnabled()
    }

    @Test
    fun bothSlidersSetByTouch_saveStoresTheAnswer() {
        val viewModel = viewModelWithUnansweredSurvey()
        composeRule.setContent { SurveyHost(viewModel) }

        composeRule.onNodeWithContentDescription(AROUSAL_TITLE).performTouchInput { click(center) }
        composeRule.onNodeWithContentDescription(VALENCE_TITLE).performTouchInput { swipe(center, centerRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(SAVE).performClick()
        composeRule.waitForIdle()

        val stored = arousalTest.responses.value.getValue(ID)
        assertNotNull(stored.arousal)
        assertNotNull(stored.valence)
        assertNotNull(stored.answeredAt)
        assertTrue(stored.arousal in 0..100 && stored.valence in 0..100)
    }

    @Test
    fun slider_losesTheNotSetDescription_onceTouched() {
        val viewModel = viewModelWithUnansweredSurvey()
        composeRule.setContent { SurveyHost(viewModel) }

        composeRule.onNodeWithContentDescription(AROUSAL_TITLE).performTouchInput { click(center) }
        composeRule.waitForIdle()

        composeRule
            .onNodeWithContentDescription(AROUSAL_TITLE)
            .assert(!notSetDescription())
        assertNotNull((viewModel.uiState.value as SurveyUiState.Content).arousal)
    }

    @Test
    fun unsetSlider_tapOnTheLeftEdge_setsTheValue() {
        val viewModel = viewModelWithUnansweredSurvey()
        composeRule.setContent { SurveyHost(viewModel) }

        // The scale's left end (value 0) starts SCALE_START_PX inside the node; the node's outer edge is no touch area.
        composeRule
            .onNodeWithContentDescription(AROUSAL_TITLE)
            .performTouchInput { click(Offset(SCALE_START_PX, center.y)) }
        composeRule.waitForIdle()

        composeRule
            .onNodeWithContentDescription(AROUSAL_TITLE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, SELECTED))
        assertEquals(0, (viewModel.uiState.value as SurveyUiState.Content).arousal)
    }

    private fun viewModelWithUnansweredSurvey(): SurveyViewModel {
        arousalTest.responses.value =
            mapOf(
                ID to
                    SurveyResponse(
                        id = ID,
                        trigger = SurveyTrigger.RANDOM,
                        momentId = null,
                        scheduledAt = SCHEDULED_AT,
                        promptedAt = SCHEDULED_AT,
                        answeredAt = null,
                        updatedAt = null,
                        arousal = null,
                        valence = null,
                    ),
            )
        return SurveyViewModel(SavedStateHandle(mapOf(SurveyViewModel.SURVEY_ID_KEY to ID)), arousalTest)
    }

    @Composable
    private fun SurveyHost(viewModel: SurveyViewModel) {
        ThelpyTheme {
            val state by viewModel.uiState.collectAsState()
            SurveyScreen(state = state, onEvent = viewModel::onEvent)
        }
    }

    private fun notSetDescription() = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, NOT_SET)

    private companion object {
        const val ID = "random-2026-03-02-0"
        const val AROUSAL_TITLE = "Pobudzenie"
        const val VALENCE_TITLE = "Nastrój"
        const val SAVE = "Zapisz"
        const val NOT_SET = "nie zaznaczono"
        const val SELECTED = "zaznaczono"
        const val SCALE_START_PX = 10f
        val SCHEDULED_AT: Instant = Instant.parse("2026-03-02T09:00:00Z")
    }
}
