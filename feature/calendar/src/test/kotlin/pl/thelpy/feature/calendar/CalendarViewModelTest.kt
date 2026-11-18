package pl.thelpy.feature.calendar

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** D-097: the calendar combines the local ratings with the sessions of the cached config (persona P-27). */
class CalendarViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // Monday 2026-03-02 09:00 Warsaw; sessions Thursday 2026-02-26 and Thursday 2026-03-05, 17:00, 50 min.
    private val clock = TestClock()
    private val today = LocalDate.of(2026, 3, 2)
    private val config = FakeConfigRepository(TestData.config)
    private val ratings = FakeRatingRepository()
    private val savedState = SavedStateHandle()

    private fun viewModel() = CalendarViewModel(config, ratings, clock, savedState)

    private suspend fun CalendarViewModel.awaitState(): CalendarUiState {
        var result: CalendarUiState? = null
        uiState.test {
            var state = awaitItem()
            while (state == CalendarUiState.Loading) state = awaitItem()
            result = state
            cancelAndIgnoreRemainingEvents()
        }
        return requireNotNull(result)
    }

    private suspend fun CalendarViewModel.awaitContent(): CalendarUiState.Content =
        awaitState() as CalendarUiState.Content

    private fun CalendarUiState.Content.day(dayOfMonth: Int): CalendarDay = days[dayOfMonth - 1]

    @Test
    fun opensOnTheCurrentMonthWithTodaySelected() =
        runTest {
            ratings.save(Rating(today.minusDays(1), face = 4, feelings = setOf(Feelings.CALM)))

            val content = viewModel().awaitContent()

            assertEquals(YearMonth.of(2026, 3), content.month)
            assertEquals(31, content.days.size)
            assertEquals(today, content.selected)
            assertTrue(content.day(2).isToday)
            assertFalse(content.day(2).isFuture)
            assertTrue(content.day(3).isFuture)
            assertTrue(content.canRateToday)
            assertTrue(content.canGoBack)
            assertFalse("no session after March", content.canGoForward)
        }

    @Test
    fun sessionDaysCarryTheVisitInWarsawTime() =
        runTest {
            val content = viewModel().awaitContent()

            assertEquals(listOf(CalendarVisit(LocalTime.of(17, 0), 50)), content.day(5).visits)
            assertTrue(content.days.filter { it.date.dayOfMonth != 5 }.all { it.visits.isEmpty() })
        }

    @Test
    fun ratingsShowTheFaceAndTheKnownFeelingsInDisplayOrder() =
        runTest {
            ratings.save(
                Rating(today, face = 2, feelings = setOf(Feelings.TIREDNESS, "nostalgia_v2", Feelings.CALM)),
            )

            val content = viewModel().awaitContent()

            assertEquals(2, content.day(2).face)
            assertEquals(listOf(Feelings.CALM, Feelings.TIREDNESS), content.day(2).feelings)
            assertNull(content.day(1).face)
            assertFalse("today is rated", content.canRateToday)
        }

    @Test
    fun ratingFollowsLiveData() =
        runTest {
            val viewModel = viewModel()
            viewModel.uiState.test {
                var state = awaitItem()
                while (state !is CalendarUiState.Content) state = awaitItem()
                assertTrue(state.canRateToday)

                ratings.save(Rating(today, face = 5, feelings = setOf(Feelings.JOY)))

                val updated = awaitItem() as CalendarUiState.Content
                assertEquals(5, updated.days[1].face)
                assertFalse(updated.canRateToday)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun noRateActionWhenTheTherapyEndedOrTheRatingWidgetIsOff() =
        runTest {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            assertFalse(viewModel().awaitContent().canRateToday)

            config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.NOTES))
            assertFalse(viewModel().awaitContent().canRateToday)
        }

    @Test
    fun withoutRatingsAndSessionsTheCalendarIsEmpty() =
        runTest {
            config.configFlow.value = TestData.config.copy(sessions = emptyList())

            assertEquals(CalendarUiState.Empty(canRate = true), viewModel().awaitState())
        }

    @Test
    fun withoutACachedConfigOnlyRatingsCount() =
        runTest {
            config.configFlow.value = null
            assertEquals(CalendarUiState.Empty(canRate = false), viewModel().awaitState())

            ratings.save(Rating(today, face = 3, feelings = setOf(Feelings.CALM)))
            val content = viewModel().awaitContent()
            assertEquals(3, content.day(2).face)
            assertFalse(content.canRateToday)
        }

    @Test
    fun switchingMonthsShowsTheirDaysAndClearsTheSelection() =
        runTest {
            val viewModel = viewModel()

            viewModel.onEvent(CalendarEvent.PreviousMonth)
            val february = viewModel.awaitContent()
            assertEquals(YearMonth.of(2026, 2), february.month)
            assertEquals(28, february.days.size)
            assertNull(february.selected)
            assertEquals(listOf(CalendarVisit(LocalTime.of(17, 0), 50)), february.day(26).visits)
            assertTrue(february.canGoForward)

            viewModel.onEvent(CalendarEvent.NextMonth)
            val march = viewModel.awaitContent()
            assertEquals(YearMonth.of(2026, 3), march.month)
            assertEquals("back in today's month, today is selected again", today, march.selected)
        }

    @Test
    fun cannotGoPastTheLastSessionOrMoreThanAYearBack() =
        runTest {
            val viewModel = viewModel()
            viewModel.awaitContent()

            viewModel.onEvent(CalendarEvent.NextMonth)
            assertEquals(YearMonth.of(2026, 3), viewModel.awaitContent().month)

            repeat(14) { viewModel.onEvent(CalendarEvent.PreviousMonth) }
            val oldest = viewModel.awaitContent()
            assertEquals(YearMonth.of(2025, 3), oldest.month)
            assertFalse(oldest.canGoBack)
        }

    @Test
    fun aLaterSessionOpensTheFollowingMonths() =
        runTest {
            // 2026-04-02 17:00 CEST (after the DST change of 29 March) = 15:00 UTC.
            val april = Session("s-april", Instant.parse("2026-04-02T15:00:00Z"), durationMinutes = 50)
            config.configFlow.value = TestData.config.copy(sessions = TestData.config.sessions + april)
            val viewModel = viewModel()
            assertTrue(viewModel.awaitContent().canGoForward)

            viewModel.onEvent(CalendarEvent.NextMonth)

            val content = viewModel.awaitContent()
            assertEquals(YearMonth.of(2026, 4), content.month)
            assertEquals(listOf(CalendarVisit(LocalTime.of(17, 0), 50)), content.day(2).visits)
            assertFalse(content.canGoForward)
        }

    @Test
    fun selectingADayKeepsItAcrossStateRestores() =
        runTest {
            val viewModel = viewModel()
            viewModel.onEvent(CalendarEvent.SelectDay(LocalDate.of(2026, 3, 5)))

            assertEquals(LocalDate.of(2026, 3, 5), viewModel.awaitContent().selected)
            assertEquals(LocalDate.of(2026, 3, 5), viewModel().awaitContent().selected)
        }

    @Test
    fun navigationEventsChangeNothing() =
        runTest {
            val viewModel = viewModel()
            val before = viewModel.awaitContent()

            viewModel.onEvent(CalendarEvent.RateToday)
            viewModel.onEvent(CalendarEvent.Back)
            viewModel.onEvent(CalendarEvent.OpenHelp)
            viewModel.onEvent(CalendarEvent.OpenProfile)

            assertEquals(before, viewModel.awaitContent())
        }
}
