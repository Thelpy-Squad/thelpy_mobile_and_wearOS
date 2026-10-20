package pl.thelpy.feature.rating.history

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDate

class RatingHistoryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()

    /** Monday 2026-03-02 (TestClock default). */
    private val today = LocalDate.of(2026, 3, 2)
    private val repository = FakeRatingRepository()

    private fun viewModel() = RatingHistoryViewModel(repository, clock)

    private suspend fun rate(
        daysAgo: Long,
        face: Int,
        vararg feelings: String,
    ) = repository.save(Rating(today.minusDays(daysAgo), face, feelings.toSet()))

    @Test
    fun weekShowsSevenDaysEndingTodayAndTheMostFrequentFeelings() =
        runTest {
            rate(0, 4, Feelings.CALM, Feelings.TIREDNESS)
            rate(1, 2, Feelings.TIREDNESS, Feelings.SADNESS)
            rate(3, 3, Feelings.TIREDNESS, Feelings.CALM, Feelings.JOY)
            rate(7, 5, Feelings.JOY) // outside the week

            viewModel().uiState.test {
                val content = awaitState<RatingHistoryUiState.Content>()
                assertEquals(HistoryPeriod.Week, content.period)
                assertEquals((6 downTo 0).map { today.minusDays(it.toLong()) }, content.days.map { it.date })
                assertEquals(listOf(null, null, null, 3, null, 2, 4), content.days.map { it.face })
                assertEquals(
                    listOf(
                        FeelingCount(Feelings.TIREDNESS, 3),
                        FeelingCount(Feelings.CALM, 2),
                        FeelingCount(Feelings.JOY, 1),
                        FeelingCount(Feelings.SADNESS, 1),
                    ),
                    content.frequentFeelings,
                )
            }
        }

    @Test
    fun monthCoversThirtyDays() =
        runTest {
            rate(0, 4, Feelings.CALM)
            rate(29, 3, Feelings.JOY)
            rate(30, 1, Feelings.ANGER) // 31 days ago
            rate(10, 2, Feelings.JOY)
            val viewModel = viewModel()

            viewModel.uiState.test {
                awaitState<RatingHistoryUiState.Empty>() // one rating in the week: little data
                viewModel.onEvent(RatingHistoryEvent.SelectPeriod(HistoryPeriod.Month))
                val month = awaitState<RatingHistoryUiState.Content>()
                assertEquals(HistoryPeriod.Month, month.period)
                assertEquals(30, month.days.size)
                assertEquals(today.minusDays(29), month.days.first().date)
                assertEquals(today, month.days.last().date)
                assertEquals(3, month.days.count { it.face != null })
                assertEquals(
                    listOf(FeelingCount(Feelings.JOY, 2), FeelingCount(Feelings.CALM, 1)),
                    month.frequentFeelings,
                )

                viewModel.onEvent(RatingHistoryEvent.SelectPeriod(HistoryPeriod.Week))
                assertEquals(HistoryPeriod.Week, awaitState<RatingHistoryUiState.Empty>().period)
            }
        }

    @Test
    fun fewerThanThreeRatingsIsLittleData() =
        runTest {
            val viewModel = viewModel()
            viewModel.uiState.test {
                val empty = awaitState<RatingHistoryUiState.Empty>()
                assertEquals(7, empty.days.size)
                assertTrue(empty.days.all { it.face == null })

                rate(0, 4, Feelings.CALM)
                assertEquals(1, awaitState<RatingHistoryUiState.Empty>().days.count { it.face != null })
                rate(1, 4, Feelings.CALM)
                assertEquals(2, awaitState<RatingHistoryUiState.Empty>().days.count { it.face != null })

                rate(2, 5, Feelings.RELIEF)
                val content = awaitState<RatingHistoryUiState.Content>()
                assertEquals(
                    listOf(FeelingCount(Feelings.CALM, 2), FeelingCount(Feelings.RELIEF, 1)),
                    content.frequentFeelings,
                )
            }
        }

    private suspend inline fun <reified T : RatingHistoryUiState> ReceiveTurbine<RatingHistoryUiState>.awaitState(): T {
        while (true) {
            val item = awaitItem()
            if (item is T) return item
        }
    }
}
