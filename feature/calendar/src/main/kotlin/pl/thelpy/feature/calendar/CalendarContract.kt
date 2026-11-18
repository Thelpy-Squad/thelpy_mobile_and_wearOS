package pl.thelpy.feature.calendar

import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** A therapy session (visit) on a calendar day, in Europe/Warsaw time. */
internal data class CalendarVisit(
    val time: LocalTime,
    val durationMinutes: Int,
)

/**
 * One day of the month grid.
 *
 * @property face rating 1–5, `null` = not rated.
 * @property feelings the known feelings of the rating in display order (unknown keys are kept in storage, D-015, but
 *   not shown).
 * @property visits sessions starting on this day (Europe/Warsaw), earliest first.
 */
internal data class CalendarDay(
    val date: LocalDate,
    val face: Int?,
    val feelings: List<String>,
    val visits: List<CalendarVisit>,
    val isToday: Boolean,
    val isFuture: Boolean,
)

/** State of the Kalendarz screen (D-097): ratings and visits of one month, everything read from the phone. */
internal sealed interface CalendarUiState {
    data object Loading : CalendarUiState

    /** No rating in the history window and no session in the config yet. */
    data class Empty(
        val canRate: Boolean,
    ) : CalendarUiState

    /**
     * @property days every day of [month], first to last.
     * @property selected the day shown below the grid, `null` = none (after switching to another month).
     * @property canRateToday the "Oceń dzień" action on today's details: rating widget on, therapy active, not rated.
     */
    data class Content(
        val month: YearMonth,
        val days: List<CalendarDay>,
        val selected: LocalDate?,
        val canGoBack: Boolean,
        val canGoForward: Boolean,
        val canRateToday: Boolean,
    ) : CalendarUiState {
        val selectedDay: CalendarDay? get() = selected?.let { date -> days.firstOrNull { it.date == date } }
    }
}

/** User actions on Kalendarz; navigation events are handled by the route, the rest by [CalendarViewModel]. */
internal sealed interface CalendarEvent {
    data object PreviousMonth : CalendarEvent

    data object NextMonth : CalendarEvent

    data class SelectDay(
        val date: LocalDate,
    ) : CalendarEvent

    data object RateToday : CalendarEvent

    data object Back : CalendarEvent

    data object OpenHelp : CalendarEvent

    data object OpenProfile : CalendarEvent
}
