package pl.thelpy.app.debug.daychart

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.app.debug.model.modelVerdict
import pl.thelpy.app.debug.model.warsaw
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDate
import java.time.LocalDateTime

/** The day chart's view model with the fake repository and a fixed clock: today is 2026-03-05, 14:30 in Warsaw. */
class DayChartViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeArousalTestRepository()
    private val clock = TestClock(LocalDateTime.of(2026, 3, 5, 14, 30), WARSAW_ZONE)
    private val today = LocalDate.of(2026, 3, 5)

    private fun viewModel() = DayChartViewModel(repository, clock, mainDispatcherRule.testDispatcher)

    private fun seed(verdicts: List<ModelVerdict>) {
        repository.verdicts.value = verdicts.associateBy { it.t }
    }

    /** The next state that is a chart, skipping the loading states before it. */
    private suspend fun ReceiveTurbine<DayChartUiState>.nextContent(): DayChartUiState.Content {
        var state = awaitItem()
        while (state !is DayChartUiState.Content) state = awaitItem()
        return state
    }

    @Test
    fun startsOnTodayWithTheWholeDayAndNoNextDay() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                val content = nextContent()

                assertEquals(today, content.data.day)
                assertTrue(content.isToday)
                assertFalse(content.canGoNext)
                assertEquals(ChartMode.FULL_DAY, content.mode)
                assertNull(content.selection)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun previousDayGoesBackAndNextDayIsIgnoredOnToday() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.NextDay)
                expectNoEvents()

                vm.onEvent(DayChartEvent.PreviousDay)
                val yesterday = nextContent()
                assertEquals(today.minusDays(1), yesterday.data.day)
                assertFalse(yesterday.isToday)
                assertTrue(yesterday.canGoNext)

                vm.onEvent(DayChartEvent.NextDay)
                assertEquals(today, nextContent().data.day)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun aDayWithoutHeartRateLoadsWithoutError() =
        runTest {
            seed(
                listOf(
                    modelVerdict(warsaw(2026, 3, 4, 10, 0), fired = true),
                    modelVerdict(warsaw(2026, 3, 4, 10, 0, 30)),
                ),
            )
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.PreviousDay)
                val content = nextContent()

                assertEquals(2, content.data.verdictCount)
                assertEquals(0, content.data.hrCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun aNewVerdictRefreshesToday() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                assertEquals(0, nextContent().data.verdictCount)

                seed(listOf(modelVerdict(warsaw(2026, 3, 5, 14, 0))))

                assertEquals(1, nextContent().data.verdictCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun zoomAtCentresTwoHoursOnTheTapAndClampsAtTheDayEnds() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                val day = nextContent().data
                vm.onEvent(DayChartEvent.ZoomAt(warsaw(2026, 3, 5, 10, 0).toEpochMilli()))
                val centred = nextContent()

                assertEquals(ChartMode.ZOOM, centred.mode)
                assertEquals(warsaw(2026, 3, 5, 9, 0).toEpochMilli(), centred.windowStartMs)

                vm.onEvent(DayChartEvent.ZoomAt(warsaw(2026, 3, 5, 0, 30).toEpochMilli()))
                assertEquals(day.startMs, nextContent().windowStartMs)

                vm.onEvent(DayChartEvent.ZoomAt(warsaw(2026, 3, 5, 23, 50).toEpochMilli()))
                assertEquals(day.endMs - ZOOM_WINDOW_MS, nextContent().windowStartMs)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun zoomOnTodayEndsAtNowAndTheButtonsMoveTheWindowByAnHourWithinTheDay() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                val day = nextContent().data
                vm.onEvent(DayChartEvent.SetMode(ChartMode.ZOOM))
                val zoomed = nextContent()
                assertEquals(warsaw(2026, 3, 5, 12, 30).toEpochMilli(), zoomed.windowStartMs)

                vm.onEvent(DayChartEvent.ShiftWindow(HOUR_MS))
                assertEquals(warsaw(2026, 3, 5, 13, 30).toEpochMilli(), nextContent().windowStartMs)

                vm.onEvent(DayChartEvent.ShiftWindow(24 * HOUR_MS))
                assertEquals(day.endMs - ZOOM_WINDOW_MS, nextContent().windowStartMs)

                vm.onEvent(DayChartEvent.PanWindow(day.startMs - HOUR_MS))
                assertEquals(day.startMs, nextContent().windowStartMs)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun zoomOnAnotherDayStartsAtTheHourOfItsFirstVerdictAndTheDayChangeResetsTheWindow() =
        runTest {
            seed(listOf(modelVerdict(warsaw(2026, 3, 4, 8, 17, 30))))
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.PreviousDay)
                nextContent()
                vm.onEvent(DayChartEvent.SetMode(ChartMode.ZOOM))

                val zoomed = nextContent()
                assertEquals(warsaw(2026, 3, 4, 8, 0).toEpochMilli(), zoomed.windowStartMs)
                assertEquals(ChartMode.ZOOM, zoomed.mode)

                vm.onEvent(DayChartEvent.NextDay)
                val next = nextContent()
                assertEquals(today, next.data.day)
                assertEquals(ChartMode.ZOOM, next.mode)
                assertEquals(warsaw(2026, 3, 5, 12, 30).toEpochMilli(), next.windowStartMs)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun aSignalAndASurveyCanBeSelectedAndDismissed() =
        runTest {
            val signalAt = warsaw(2026, 3, 5, 10, 0)
            seed(listOf(modelVerdict(signalAt, fired = true)))
            repository.responses.value =
                mapOf(
                    "model-${signalAt.toEpochMilli()}" to
                        SurveyResponse(
                            id = "model-${signalAt.toEpochMilli()}",
                            trigger = SurveyTrigger.MODEL,
                            momentId = null,
                            scheduledAt = signalAt,
                            promptedAt = signalAt,
                            answeredAt = null,
                            updatedAt = null,
                            arousal = null,
                            valence = null,
                        ),
                )
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.SelectSignal(signalAt))
                val signal = nextContent().selection as DayChartSelection.Signal
                assertEquals(signalAt, signal.signal.t)

                vm.onEvent(DayChartEvent.SelectSurvey("model-${signalAt.toEpochMilli()}"))
                val survey = nextContent().selection as DayChartSelection.Survey
                assertEquals(SurveyTrigger.MODEL, survey.survey.trigger)
                assertFalse(survey.survey.answered)

                vm.onEvent(DayChartEvent.DismissSelection)
                assertNull(nextContent().selection)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private companion object {
        const val HOUR_MS = 3_600_000L
    }
}
