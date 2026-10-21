package pl.thelpy.feature.rating

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class RatingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()

    /** Monday 2026-03-02 (TestClock default, 09:00 Warsaw). */
    private val today = LocalDate.of(2026, 3, 2)
    private val repository = FakeRatingRepository()
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val takeToSession = TakeToSession(notes, NoteCycleSync(config, notes, SessionCalendar(clock)))

    private fun viewModel(repo: RatingRepository = repository) = RatingViewModel(repo, config, takeToSession, clock)

    @Test
    fun startsEmptyWithTheLastSevenDays() =
        runTest {
            repository.save(Rating(today.minusDays(2), face = 2, feelings = setOf(Feelings.SADNESS)))
            repository.save(Rating(today.minusDays(9), face = 5, feelings = emptySet()))

            viewModel().uiState.test {
                val content = awaitContent()
                assertEquals(today, content.date)
                assertEquals(Feelings.rows, content.feelingRows)
                assertTrue(content.selectedFeelings.isEmpty())
                assertNull(content.face)
                assertFalse(content.canContinue)
                assertFalse(content.canSave)
                assertEquals((6 downTo 0).map { today.minusDays(it.toLong()) }, content.week.map { it.date })
                assertEquals(listOf(null, null, null, null, 2, null, null), content.week.map { it.face })
            }
        }

    @Test
    fun afterTheTherapyEndedNothingCanBeRated() =
        runTest {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            val viewModel = viewModel()
            viewModel.uiState.test {
                assertTrue(awaitContentMatching { it.readOnly }.readOnly)
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                viewModel.onEvent(RatingEvent.SelectFace(4))
                viewModel.onEvent(RatingEvent.Save)
                expectNoEvents()
            }
            assertNull(repository.observeRating(today).first())
        }

    @Test
    fun togglingFeelingsEnablesNextAndFaceEnablesSave() =
        runTest {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                assertTrue(awaitContent().canContinue)

                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                assertFalse(awaitContent().canContinue)

                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.JOY))
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.ANGER))
                val selected = awaitContentMatching { it.selectedFeelings.size == 2 }
                assertEquals(listOf(Feelings.JOY, Feelings.ANGER), selected.visibleSelection)
                assertFalse(selected.canSave)

                viewModel.onEvent(RatingEvent.SelectFace(4))
                val withFace = awaitContent()
                assertEquals(4, withFace.face)
                assertTrue(withFace.canSave)
            }
        }

    @Test
    fun threeFeelingsAndFaceFourAreSavedAndPresentAfterRestart() =
        runTest {
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.TIREDNESS))
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.UNEASE))
                viewModel.onEvent(RatingEvent.SelectFace(4))
                viewModel.onEvent(RatingEvent.Save)

                assertEquals(RatingEffect.Saved, awaitItem())
            }
            val expected = Rating(today, face = 4, feelings = setOf(Feelings.CALM, Feelings.TIREDNESS, Feelings.UNEASE))
            assertEquals(mapOf(today to expected), repository.ratingsFlow.value)

            // A new ViewModel (process restart / reopening the flow) starts from today's stored rating.
            viewModel().uiState.test {
                val restored = awaitContent()
                assertEquals(expected.feelings, restored.selectedFeelings)
                assertEquals(4, restored.face)
                assertEquals(4, restored.week.last().face)
            }
        }

    @Test
    fun editingReplacesTheRatingOfTheDayAndKeepsUnknownKeys() =
        runTest {
            repository.save(Rating(today, face = 2, feelings = setOf(Feelings.SADNESS, "nostalgia_v2")))
            val viewModel = viewModel()
            viewModel.uiState.test {
                val restored = awaitContent()
                assertEquals(listOf(Feelings.SADNESS), restored.visibleSelection)
                assertEquals(2, restored.face)
                cancelAndIgnoreRemainingEvents()
            }
            viewModel.effect.test {
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.RELIEF))
                viewModel.onEvent(RatingEvent.SelectFace(3))
                viewModel.onEvent(RatingEvent.Save)
                assertEquals(RatingEffect.Saved, awaitItem())
            }

            assertEquals(1, repository.ratingsFlow.value.size)
            assertEquals(
                Rating(today, face = 3, feelings = setOf(Feelings.SADNESS, "nostalgia_v2", Feelings.RELIEF)),
                repository.ratingsFlow.value[today],
            )
        }

    @Test
    fun saveIsIgnoredWithoutFaceOrWithoutVisibleFeeling() =
        runTest {
            repository.save(Rating(today.minusDays(1), face = 3, feelings = emptySet()))
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                viewModel.onEvent(RatingEvent.Save)
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                viewModel.onEvent(RatingEvent.ToggleFeeling("nostalgia_v2"))
                viewModel.onEvent(RatingEvent.SelectFace(5))
                viewModel.onEvent(RatingEvent.Save)
                viewModel.onEvent(RatingEvent.SelectFace(6))
                expectNoEvents()
            }
            assertNull(repository.ratingsFlow.value[today])
        }

    @Test
    fun theFlowRatesTheDayItWasOpenedOn() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 2, 23, 58))
            val viewModel = viewModel()
            clock.advanceBy(Duration.ofMinutes(5))
            viewModel.effect.test {
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.CALM))
                viewModel.onEvent(RatingEvent.SelectFace(5))
                viewModel.onEvent(RatingEvent.Save)
                assertEquals(RatingEffect.Saved, awaitItem())
            }
            assertEquals(setOf(today), repository.ratingsFlow.value.keys)

            // After midnight a new flow rates the new day and starts empty.
            viewModel().uiState.test {
                val next = awaitContent()
                assertEquals(today.plusDays(1), next.date)
                assertNull(next.face)
            }
        }

    @Test
    fun failedSaveKeepsTheDraftAndReportsIt() =
        runTest {
            val failing =
                object : RatingRepository by repository {
                    override suspend fun save(rating: Rating): Unit = throw IOException("disk full")
                }
            val viewModel = viewModel(failing)
            viewModel.effect.test {
                viewModel.onEvent(RatingEvent.ToggleFeeling(Feelings.JOY))
                viewModel.onEvent(RatingEvent.SelectFace(2))
                viewModel.onEvent(RatingEvent.Save)
                assertEquals(RatingEffect.SaveFailed, awaitItem())
            }
            viewModel.uiState.test {
                val content = awaitContent()
                assertFalse(content.saving)
                assertEquals(2, content.face)
                assertTrue(content.canSave)
            }
        }

    @Test
    fun takeFeelingsToSession_addsAndRemovesNoteItems_andUndoRestores() =
        runTest {
            repository.save(Rating(today, face = 4, feelings = setOf(Feelings.CALM, Feelings.UNEASE)))
            val labels = mapOf(Feelings.CALM to "Spokój", Feelings.UNEASE to "Niepokój")
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    val content = awaitContentMatching { it.selectedFeelings.isNotEmpty() }
                    assertTrue(content.canTakeFeelingsToSession)
                    assertFalse(content.feelingsTakenToSession)

                    viewModel.onEvent(RatingEvent.TakeFeelingsToSession(added = true, labels = labels))
                    assertTrue(awaitContentMatching { it.feelingsTakenToSession }.feelingsTakenToSession)
                    assertEquals(labels, noteFeelings())

                    viewModel.onEvent(RatingEvent.TakeFeelingsToSession(added = false, labels = labels))
                    awaitContentMatching { !it.feelingsTakenToSession }
                    assertTrue(noteFeelings().isEmpty())

                    // "Cofnij" after the removal puts both feelings back.
                    viewModel.onEvent(RatingEvent.UndoTakeFeelingsToSession)
                    awaitContentMatching { it.feelingsTakenToSession }
                    assertEquals(labels, noteFeelings())
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(RatingEffect.FeelingsTakenToSession(added = true), awaitItem())
                assertEquals(RatingEffect.FeelingsTakenToSession(added = false), awaitItem())
                expectNoEvents()
            }
            // Only the feeling names go into the note.
            assertTrue(
                notes.activeNote
                    .first()
                    ?.items
                    .orEmpty()
                    .all { it.momentId == null },
            )
        }

    @Test
    fun withoutTheNotesWidget_takeToSessionIsNotOffered() =
        runTest {
            config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.WELLBEING_RATING))
            repository.save(Rating(today, face = 4, feelings = setOf(Feelings.CALM)))
            viewModel().uiState.test {
                assertFalse(awaitContentMatching { it.selectedFeelings.isNotEmpty() }.canTakeFeelingsToSession)
            }
        }

    private suspend fun noteFeelings(): Map<String, String> =
        notes.activeNote
            .first()
            ?.items
            .orEmpty()
            .associate { checkNotNull(it.feeling) to it.label }

    private suspend fun ReceiveTurbine<RatingUiState>.awaitContent(): RatingUiState.Content =
        awaitContentMatching { true }

    private suspend fun ReceiveTurbine<RatingUiState>.awaitContentMatching(
        predicate: (RatingUiState.Content) -> Boolean,
    ): RatingUiState.Content {
        while (true) {
            val item = awaitItem()
            if (item is RatingUiState.Content && predicate(item)) return item
        }
    }
}
