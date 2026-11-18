package pl.thelpy.feature.calendar

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/**
 * Kalendarz (D-097): the month grid of daily ratings ([RatingRepository], local only) and the sessions of the cached
 * config ([ConfigRepository.config], read only). No network call: the screen never refreshes the config itself.
 *
 * The visible month and the selected day live in the [SavedStateHandle]. Months reach from [HISTORY_MONTHS] before
 * the current one to the month of the last known session (at least the current month).
 */
@HiltViewModel
internal class CalendarViewModel
    @Inject
    constructor(
        configRepository: ConfigRepository,
        ratingRepository: RatingRepository,
        private val clock: Clock,
        private val savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val openedOn: LocalDate = clock.today()
        private val firstMonth: YearMonth = YearMonth.from(openedOn).minusMonths(HISTORY_MONTHS)
        private var lastMonth: YearMonth = YearMonth.from(openedOn)

        val uiState: StateFlow<CalendarUiState> =
            combine(
                configRepository.config,
                ratingRepository.observeRatings(firstMonth.atDay(1), openedOn),
                savedStateHandle.getStateFlow<String?>(KEY_MONTH, null),
                savedStateHandle.getStateFlow(KEY_SELECTED, openedOn.toString()),
            ) { config, ratings, month, selected ->
                state(config, ratings, month?.let(YearMonth::parse), selected.takeIf { it.isNotEmpty() })
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CalendarUiState.Loading)

        fun onEvent(event: CalendarEvent) {
            when (event) {
                CalendarEvent.PreviousMonth -> showMonth(visibleMonth().minusMonths(1))

                CalendarEvent.NextMonth -> showMonth(visibleMonth().plusMonths(1))

                is CalendarEvent.SelectDay -> savedStateHandle[KEY_SELECTED] = event.date.toString()

                // Navigation is handled by the route.
                CalendarEvent.RateToday, CalendarEvent.Back, CalendarEvent.OpenHelp, CalendarEvent.OpenProfile -> Unit
            }
        }

        private fun visibleMonth(): YearMonth =
            savedStateHandle.get<String>(KEY_MONTH)?.let(YearMonth::parse) ?: YearMonth.from(clock.today())

        /** Today stays selected in its own month; another month opens without a selection. */
        private fun showMonth(month: YearMonth) {
            if (month < firstMonth || month > lastMonth) return
            val today = clock.today()
            savedStateHandle[KEY_MONTH] = month.toString()
            savedStateHandle[KEY_SELECTED] = if (YearMonth.from(today) == month) today.toString() else ""
        }

        private fun state(
            config: PatientConfig?,
            ratings: List<Rating>,
            savedMonth: YearMonth?,
            selected: String?,
        ): CalendarUiState {
            val sessions = config?.sessions.orEmpty()
            val canRate =
                config != null &&
                    config.therapyStatus != TherapyStatus.ENDED &&
                    WidgetType.WELLBEING_RATING in config.widgets
            if (sessions.isEmpty() && ratings.isEmpty()) return CalendarUiState.Empty(canRate = canRate)

            val today = clock.today()
            val currentMonth = YearMonth.from(today)
            val lastSessionMonth = sessions.maxOfOrNull { YearMonth.from(it.startsAt.warsawDate()) }
            lastMonth = maxOf(currentMonth, lastSessionMonth ?: currentMonth)
            val month = (savedMonth ?: currentMonth).coerceIn(firstMonth, lastMonth)
            val days = monthDays(month, today, ratings.associateBy { it.date }, sessions)
            return CalendarUiState.Content(
                month = month,
                days = days,
                selected = selected?.let(LocalDate::parse)?.takeIf { YearMonth.from(it) == month },
                canGoBack = month > firstMonth,
                canGoForward = month < lastMonth,
                canRateToday = canRate && ratings.none { it.date == today },
            )
        }

        private fun monthDays(
            month: YearMonth,
            today: LocalDate,
            ratings: Map<LocalDate, Rating>,
            sessions: List<Session>,
        ): List<CalendarDay> {
            val visits =
                sessions
                    .sortedBy { it.startsAt }
                    .groupBy({ it.startsAt.warsawDate() }) { session ->
                        CalendarVisit(
                            time = session.startsAt.atZone(WARSAW_ZONE).toLocalTime(),
                            durationMinutes = session.durationMinutes,
                        )
                    }
            return (1..month.lengthOfMonth()).map { dayOfMonth ->
                val date = month.atDay(dayOfMonth)
                val rating = ratings[date]
                CalendarDay(
                    date = date,
                    face = rating?.face,
                    feelings = rating?.feelings.orEmpty().let { chosen -> Feelings.known.filter { it in chosen } },
                    visits = visits[date].orEmpty(),
                    isToday = date == today,
                    isFuture = date.isAfter(today),
                )
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L

            /** How far back the calendar goes (months before the current one). */
            const val HISTORY_MONTHS = 12L

            const val KEY_MONTH = "calendar_month"
            const val KEY_SELECTED = "calendar_selected"
        }
    }
