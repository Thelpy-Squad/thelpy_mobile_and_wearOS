package pl.thelpy.feature.moments.survey

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import java.time.Instant

class SurveyViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scheduledAt: Instant = Instant.parse("2026-03-02T09:00:00Z")

    private fun viewModel(
        id: String,
        arousalTest: FakeArousalTestRepository,
    ) = SurveyViewModel(
        savedStateHandle = SavedStateHandle(mapOf(SurveyViewModel.SURVEY_ID_KEY to id)),
        arousalTest = arousalTest,
    )

    /** A RANDOM prompt, as the planner posts it, and its id. */
    private suspend fun prompt(arousalTest: FakeArousalTestRepository): String =
        arousalTest.onRandomPrompted(RANDOM_ID, scheduledAt)

    @Test
    fun unknownId_isNotFound() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel("random-unknown", FakeArousalTestRepository()).uiState.test {
                assertEquals(SurveyUiState.NotFound, awaitState())
            }
        }

    @Test
    fun withTheTestOff_isNotFound_evenWithARow() =
        runTest(mainDispatcherRule.testDispatcher) {
            val arousalTest = FakeArousalTestRepository(enabled = false)
            arousalTest.responses.value = mapOf(RANDOM_ID to row())
            viewModel(RANDOM_ID, arousalTest).uiState.test {
                assertEquals(SurveyUiState.NotFound, awaitState())
            }
        }

    @Test
    fun saveNeedsBothSliders_thenStoresTheAnswerAndCloses() =
        runTest(mainDispatcherRule.testDispatcher) {
            val arousalTest = FakeArousalTestRepository()
            val id = prompt(arousalTest)
            val viewModel = viewModel(id, arousalTest)
            viewModel.effect.test {
                viewModel.uiState.test {
                    val empty = awaitState() as SurveyUiState.Content
                    assertFalse(empty.canSave)
                    viewModel.onEvent(SurveyEvent.Save)
                    expectNoEvents()
                    viewModel.onEvent(SurveyEvent.ArousalChanged(40))
                    assertFalse((awaitItem() as SurveyUiState.Content).canSave)
                    viewModel.onEvent(SurveyEvent.ValenceChanged(70))
                    assertTrue((awaitItem() as SurveyUiState.Content).canSave)
                    viewModel.onEvent(SurveyEvent.Save)
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(SurveyEffect.Close, awaitItem())
            }
            val stored = arousalTest.responses.value.getValue(id)
            assertEquals(40, stored.arousal)
            assertEquals(70, stored.valence)
            assertNotNull(stored.answeredAt)
        }

    @Test
    fun notNow_closesAndStoresNothing() =
        runTest(mainDispatcherRule.testDispatcher) {
            val arousalTest = FakeArousalTestRepository()
            val id = prompt(arousalTest)
            val viewModel = viewModel(id, arousalTest)
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(SurveyEvent.ArousalChanged(40))
                    awaitItem()
                    viewModel.onEvent(SurveyEvent.Close)
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(SurveyEffect.Close, awaitItem())
            }
            val stored = arousalTest.responses.value.getValue(id)
            assertNull(stored.arousal)
            assertNull(stored.valence)
            assertNull(stored.answeredAt)
        }

    @Test
    fun alreadyAnswered_showsTheStoredSliders_andTheyCanBeChanged() =
        runTest(mainDispatcherRule.testDispatcher) {
            val arousalTest = FakeArousalTestRepository()
            val id = prompt(arousalTest)
            arousalTest.answer(id, arousal = 30, valence = 80)
            viewModel(id, arousalTest).uiState.test {
                val answered = awaitState() as SurveyUiState.Content
                assertTrue(answered.alreadyAnswered)
                assertEquals(30, answered.arousal)
                assertEquals(80, answered.valence)
                assertTrue(answered.canSave)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun row() =
        SurveyResponse(
            id = RANDOM_ID,
            trigger = SurveyTrigger.RANDOM,
            momentId = null,
            scheduledAt = scheduledAt,
            promptedAt = scheduledAt,
            answeredAt = null,
            updatedAt = null,
            arousal = null,
            valence = null,
        )

    /** Skips the initial [SurveyUiState.Loading] (it may or may not be observed before the first value). */
    private suspend fun ReceiveTurbine<SurveyUiState>.awaitState(): SurveyUiState {
        var state = awaitItem()
        while (state == SurveyUiState.Loading) state = awaitItem()
        return state
    }

    private companion object {
        const val RANDOM_ID = "random-2026-03-02-0"
    }
}
