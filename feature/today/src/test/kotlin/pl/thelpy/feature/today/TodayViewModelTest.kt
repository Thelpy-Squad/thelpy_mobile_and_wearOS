package pl.thelpy.feature.today

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TaskKind
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeTaskRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** T-032: Dziś cards are derived from the config widgets and live local data (persona P-27). */
class TodayViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // Monday 2026-03-02 09:00 Warsaw; next session Thursday 2026-03-05 17:00.
    private val clock = TestClock()
    private val today = LocalDate.of(2026, 3, 2)
    private val config = FakeConfigRepository(TestData.config)
    private val ratings = FakeRatingRepository()
    private val moments = FakeMomentRepository(clock)
    private val tasks = FakeTaskRepository(TestData.tasks)
    private val notes = FakeNotesRepository(clock)
    private val settings = FakeSettingsRepository()

    private fun viewModel() = TodayViewModel(config, ratings, moments, tasks, notes, settings, clock)

    private suspend fun content(vm: TodayViewModel): TodayUiState.Content {
        var result: TodayUiState.Content? = null
        vm.uiState.test {
            var state = awaitItem()
            while (state !is TodayUiState.Content) state = awaitItem()
            result = state
            cancelAndIgnoreRemainingEvents()
        }
        return requireNotNull(result)
    }

    @Test
    fun defaultWidgetsShowAllFourCardsInSpecOrder() =
        runTest {
            val content = content(viewModel())

            assertEquals(
                listOf(
                    TodayCard.Rating(face = null),
                    TodayCard.Moments(toDescribe = 0, learning = false),
                    TodayCard.Tasks(done = 0, total = 2),
                    TodayCard.Notes(snippet = null),
                ),
                content.cards,
            )
            assertTrue(content.canMarkMoment)
            assertFalse(content.therapyEnded)
            assertEquals(TodayGreeting.Day, content.greeting)
            assertEquals(
                TodaySession(LocalDate.of(2026, 3, 5), LocalTime.of(17, 0), 3, false, "Marta Wiśniewska"),
                content.session,
            )
        }

    @Test
    fun singleWidgetShowsOnlyTheRatingCardAndNoMarkMoment() =
        runTest {
            config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.WELLBEING_RATING))

            val content = content(viewModel())

            assertEquals(listOf(TodayCard.Rating(face = null)), content.cards)
            assertFalse(content.canMarkMoment)
        }

    @Test
    fun reservedWidgetTypesAddNoCards() =
        runTest {
            config.configFlow.value =
                TestData.config.copy(widgets = linkedSetOf(WidgetType.INSIGHT, WidgetType.UNKNOWN, WidgetType.NOTES))

            val content = content(viewModel())

            assertEquals(listOf(TodayCard.Notes(snippet = null)), content.cards)
            assertFalse(content.canMarkMoment)
        }

    @Test
    fun noWidgetsLeavesNoCards() =
        runTest {
            config.configFlow.value = TestData.config.copy(widgets = emptySet())

            assertTrue(content(viewModel()).cards.isEmpty())
        }

    @Test
    fun cardsFollowLiveData() =
        runTest {
            ratings.save(Rating(today, face = 4, feelings = setOf("calm")))
            ratings.save(Rating(today.minusDays(1), face = 1, feelings = emptySet()))
            moments.record(MomentSource.WATCH, clock.instant().minusSeconds(3_600))
            moments.record(MomentSource.MANUAL, clock.instant().minusSeconds(60))
            tasks.complete(TestData.tasks[0].id, today, note = null)
            notes.saveSection("talk", "O czym chcę porozmawiać", "  Rozmowa\n z mamą  ")
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "   ")

            val content = content(viewModel())

            assertEquals(
                listOf(
                    TodayCard.Rating(face = 4),
                    TodayCard.Moments(toDescribe = 2, learning = false),
                    TodayCard.Tasks(done = 1, total = 2),
                    TodayCard.Notes(snippet = "Rozmowa z mamą"),
                ),
                content.cards,
            )
        }

    /** D-097: the calendar card shows Monday to Sunday of this week with the faces and the session day. */
    @Test
    fun weekStripShowsThisWeeksRatingsAndTheSessionDay() =
        runTest {
            ratings.save(Rating(today, face = 4, feelings = setOf("calm")))
            ratings.save(Rating(today.minusDays(1), face = 1, feelings = emptySet()))

            val week = content(viewModel()).week

            assertEquals((0L until 7L).map { today.plusDays(it) }, week.map { it.date })
            assertEquals(listOf(4, null, null, null, null, null, null), week.map { it.face })
            assertEquals(listOf(false, false, false, true, false, false, false), week.map { it.session })
        }

    @Test
    fun weekStripStartsOnMondayMidWeek() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 8, 20, 0))
            ratings.save(Rating(LocalDate.of(2026, 3, 8), face = 5, feelings = setOf("joy")))

            val content = content(viewModel())

            assertEquals(today, content.week.first().date)
            assertEquals(5, content.week.last().face)
            assertEquals(TodayCard.Rating(face = 5), content.cards.first())
        }

    @Test
    fun noWeekStripWithoutTheRatingWidget() =
        runTest {
            config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.NOTES))

            assertTrue(content(viewModel()).week.isEmpty())
        }

    @Test
    fun learningPeriodMarksTheMomentsCard() =
        runTest {
            settings.settingsFlow.value = AppSettings(learningStartDate = today.minusDays(6))
            val learning = content(viewModel())
            assertTrue(learning.learning)
            assertEquals(TodayCard.Moments(toDescribe = 0, learning = true), learning.cards[1])

            settings.settingsFlow.value = AppSettings(learningStartDate = today.minusDays(7))
            assertFalse(content(viewModel()).learning)
        }

    @Test
    fun therapyEndedHidesSessionAndMarkMoment() =
        runTest {
            settings.settingsFlow.value = AppSettings(learningStartDate = today)
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)

            val content = content(viewModel())

            assertTrue(content.therapyEnded)
            assertNull(content.session)
            assertFalse(content.canMarkMoment)
            assertFalse(content.learning)
            assertEquals(4, content.cards.size)
        }

    @Test
    fun sessionDayShowsTodaysSessionWithTheSessionView() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 19, 0))

            val content = content(viewModel())

            assertEquals(TodayGreeting.Evening, content.greeting)
            assertEquals(
                TodaySession(LocalDate.of(2026, 3, 5), LocalTime.of(17, 0), 0, true, "Marta Wiśniewska"),
                content.session,
            )
        }

    @Test
    fun withoutCacheTheViewModelRefreshesAndShowsErrorThenRetries() =
        runTest {
            config.configFlow.value = null
            config.refreshFailure = AppError.Network()
            val vm = viewModel()

            vm.uiState.test {
                var first = awaitItem()
                if (first == TodayUiState.Loading) first = awaitItem()
                assertEquals(TodayUiState.Error, first)

                config.refreshFailure = null
                config.remoteConfig = TestData.config
                vm.onEvent(TodayEvent.Retry)
                var state = awaitItem()
                while (state !is TodayUiState.Content) state = awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(2, config.refreshCalls.calls.size)
        }

    @Test
    fun markMomentRecordsAManualMomentAndEmitsTheSnackbar() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 2, 14, 32, 45))
            val vm = viewModel()

            vm.effects.test {
                vm.onEvent(TodayEvent.MarkMoment)
                val effect = awaitItem() as TodayEffect.MomentMarked
                assertEquals(LocalTime.of(14, 32), effect.time)
                val moment = moments.momentsFlow.value.single()
                assertEquals(moment.id, effect.momentId)
                assertEquals(MomentSource.MANUAL, moment.source)
                assertEquals(Instant.parse("2026-03-02T13:32:45Z"), moment.startedAt)
            }
        }

    @Test
    fun todaysTasksCoverRecurringDaysAndOpenOneOffTasks() {
        val recurringMon = task("a", TaskKind.RECURRING, setOf(DayOfWeek.MONDAY))
        val recurringTue = task("b", TaskKind.RECURRING, setOf(DayOfWeek.TUESDAY))
        val onceOpen = task("c", TaskKind.ONCE, emptySet())
        val onceDoneEarlier = task("d", TaskKind.ONCE, emptySet())
        val onceDoneToday = task("e", TaskKind.ONCE, emptySet())
        val inactive = task("f", TaskKind.RECURRING, DayOfWeek.entries.toSet()).copy(active = false)
        val completions =
            listOf(
                TaskCompletion("1", "a", today, null),
                TaskCompletion("2", "d", today.minusDays(2), null),
                TaskCompletion("3", "e", today, null),
                TaskCompletion("4", "b", today.minusDays(6), null),
            )

        val progress =
            todayTaskProgress(
                listOf(recurringMon, recurringTue, onceOpen, onceDoneEarlier, onceDoneToday, inactive),
                completions,
                today,
            )

        assertEquals(TodayCard.Tasks(done = 2, total = 3), progress)
    }

    private fun task(
        id: String,
        kind: TaskKind,
        days: Set<DayOfWeek>,
    ) = HomeworkTask(id, "Zadanie $id", "", kind, days, null, null, active = true)
}
