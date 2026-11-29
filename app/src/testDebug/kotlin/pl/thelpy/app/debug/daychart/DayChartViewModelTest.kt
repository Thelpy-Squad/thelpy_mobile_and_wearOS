package pl.thelpy.app.debug.daychart

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant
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

    /** Four fired steps from [start], 30 s apart: one raw signal, kept by persistence at its third step. */
    private fun firedRun(start: Instant): List<ModelVerdict> =
        (0 until FIRED_STEPS).map { modelVerdict(start.plusSeconds(STEP_SECONDS * it), fired = true) }

    /** The next state that is a chart, skipping the loading states before it. */
    private suspend fun ReceiveTurbine<DayChartUiState>.nextContent(): DayChartUiState.Content {
        var state = awaitItem()
        while (state !is DayChartUiState.Content) state = awaitItem()
        return state
    }

    /** The next state that is an error, skipping the states before it. */
    private suspend fun ReceiveTurbine<DayChartUiState>.nextError(): DayChartUiState.Error {
        var state = awaitItem()
        while (state !is DayChartUiState.Error) state = awaitItem()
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
                assertNull(content.selectedSignal)
                assertNull(content.selectedSurvey)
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
    fun theChartReloadsEveryMinuteSoTheTrailingGapMovesWithoutANewVerdict() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                val first = nextContent()
                assertEquals(
                    warsaw(2026, 3, 5, 14, 30).toEpochMilli(),
                    first.data.noData
                        .last()
                        .endMs,
                )

                clock.advanceBy(Duration.ofMinutes(1))
                advanceTimeBy(ONE_MINUTE_MS)
                runCurrent()

                assertEquals(
                    warsaw(2026, 3, 5, 14, 31).toEpochMilli(),
                    nextContent()
                        .data.noData
                        .last()
                        .endMs,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun aFailedLoadShowsTheErrorAndTheDayPickerStillMoves() =
        runTest {
            val vm = DayChartViewModel(UnreadableVerdicts(repository), clock, mainDispatcherRule.testDispatcher)

            vm.uiState.test {
                assertEquals(DayChartUiState.Error(today, isToday = true, canGoNext = false), nextError())

                vm.onEvent(DayChartEvent.PreviousDay)

                assertEquals(DayChartUiState.Error(today.minusDays(1), isToday = false, canGoNext = true), nextError())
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
    fun choosingTheZoomAgainKeepsAPannedWindow() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.SetMode(ChartMode.ZOOM))
                nextContent()
                vm.onEvent(DayChartEvent.PanWindow(warsaw(2026, 3, 5, 8, 0).toEpochMilli()))
                assertEquals(warsaw(2026, 3, 5, 8, 0).toEpochMilli(), nextContent().windowStartMs)

                vm.onEvent(DayChartEvent.SetMode(ChartMode.ZOOM))
                vm.onEvent(DayChartEvent.ShiftWindow(HOUR_MS))

                assertEquals(warsaw(2026, 3, 5, 9, 0).toEpochMilli(), nextContent().windowStartMs)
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
                assertEquals(signalAt, nextContent().selectedSignal?.t)

                vm.onEvent(DayChartEvent.SelectSurvey("model-${signalAt.toEpochMilli()}"))
                val survey = nextContent()
                assertNull(survey.selectedSignal)
                assertEquals(SurveyTrigger.MODEL, survey.selectedSurvey?.trigger)
                assertFalse(requireNotNull(survey.selectedSurvey).answered)

                vm.onEvent(DayChartEvent.DismissSelection)
                val dismissed = nextContent()
                assertNull(dismissed.selectedSignal)
                assertNull(dismissed.selectedSurvey)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun theSelectedSignalShowsItsRefreshedFlagsAndIsDroppedWhenItIsGone() =
        runTest {
            val signalAt = warsaw(2026, 3, 5, 10, 20)
            val run = firedRun(signalAt)
            // The run at 10:00 has its alert at 10:01, 20 min before this one: its cooldown drops the 10:21 alert.
            seed(firedRun(warsaw(2026, 3, 5, 10, 0)) + run)
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.SelectSignal(signalAt))
                assertFalse(requireNotNull(nextContent().selectedSignal).mutePersistenceCooldown)

                seed(run)
                val refreshed = requireNotNull(nextContent().selectedSignal)
                assertEquals(signalAt, refreshed.t)
                assertTrue(refreshed.mutePersistenceCooldown)

                seed(emptyList())
                assertNull(nextContent().selectedSignal)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun aDayChangeClearsTheSelection() =
        runTest {
            val signalAt = warsaw(2026, 3, 5, 10, 0)
            seed(firedRun(signalAt))
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.SelectSignal(signalAt))
                assertEquals(signalAt, nextContent().selectedSignal?.t)

                vm.onEvent(DayChartEvent.PreviousDay)
                assertNull(nextContent().selectedSignal)

                vm.onEvent(DayChartEvent.NextDay)
                assertNull(nextContent().selectedSignal)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun aDayIsTwentyThreeHoursLongAndTheVerdictsOfTheDayBeforeCountForItsCooldown() =
        runTest {
            val marchClock = TestClock(LocalDateTime.of(2026, 3, 30, 12, 0), WARSAW_ZONE)
            // The run at 23:50 on the 28th is 20 min before the 00:10 run of the 29th: the cooldown drops the 29th's alert.
            seed(firedRun(warsaw(2026, 3, 28, 23, 50)) + firedRun(warsaw(2026, 3, 29, 0, 10)))
            val vm = DayChartViewModel(repository, marchClock, mainDispatcherRule.testDispatcher)

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.PreviousDay)
                val day = nextContent()

                assertEquals(LocalDate.of(2026, 3, 29), day.data.day)
                assertEquals(23 * HOUR_MS, day.data.endMs - day.data.startMs)
                assertEquals(listOf(warsaw(2026, 3, 29, 0, 10)), day.data.signals.map { it.t })
                assertFalse(
                    day.data.signals
                        .single()
                        .mutePersistenceCooldown,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun openingTheScreenAgainStartsOnTodayInTheFullDay() =
        runTest {
            val vm = viewModel()

            vm.uiState.test {
                nextContent()
                vm.onEvent(DayChartEvent.PreviousDay)
                assertEquals(today.minusDays(1), nextContent().data.day)
                vm.onEvent(DayChartEvent.SetMode(ChartMode.ZOOM))
                assertEquals(ChartMode.ZOOM, nextContent().mode)

                vm.onEvent(DayChartEvent.Opened)

                val reopened = nextContent()
                assertEquals(today, reopened.data.day)
                assertEquals(ChartMode.FULL_DAY, reopened.mode)
                assertNull(reopened.selectedSignal)
                cancelAndIgnoreRemainingEvents()
            }
        }

    /** The fake, except that the verdicts of a day cannot be read: the load of the chart fails. */
    private class UnreadableVerdicts(
        fake: FakeArousalTestRepository,
    ) : ArousalTestRepository by fake {
        override suspend fun verdictsBetween(
            from: Instant,
            until: Instant,
        ): List<ModelVerdict> = error("the store is closed")
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val ONE_MINUTE_MS = 60_000L
        const val STEP_SECONDS = 30L
        const val FIRED_STEPS = 4
    }
}
