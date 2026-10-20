package pl.thelpy.feature.rating.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.model.Rating
import pl.thelpy.feature.rating.RatingDay
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** P14: the ratings of the last 7 or 30 days, read from the phone only (RatingRepository has no network path). */
@HiltViewModel
internal class RatingHistoryViewModel
    @Inject
    constructor(
        private val ratingRepository: RatingRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val period = MutableStateFlow(HistoryPeriod.Week)

        @OptIn(ExperimentalCoroutinesApi::class)
        val uiState: StateFlow<RatingHistoryUiState> =
            period
                .flatMapLatest { selected ->
                    val today = clock.today()
                    val from = today.minusDays(selected.days - 1L)
                    ratingRepository.observeRatings(from, today).map { ratings -> state(selected, from, ratings) }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RatingHistoryUiState.Loading)

        fun onEvent(event: RatingHistoryEvent) {
            when (event) {
                is RatingHistoryEvent.SelectPeriod -> period.value = event.period
            }
        }

        private fun state(
            selected: HistoryPeriod,
            from: LocalDate,
            ratings: List<Rating>,
        ): RatingHistoryUiState {
            val byDate = ratings.associateBy { it.date }
            val days =
                (0 until selected.days).map { offset ->
                    val day = from.plusDays(offset.toLong())
                    RatingDay(day, byDate[day]?.face)
                }
            return if (ratings.size < MIN_RATED_DAYS) {
                RatingHistoryUiState.Empty(selected, days)
            } else {
                RatingHistoryUiState.Content(selected, days, mostFrequentFeelings(ratings))
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
