package pl.thelpy.feature.calendar

import pl.thelpy.core.model.Feelings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * Sample states for previews and screenshot tests (persona P-27, SPEC §9.2): March 2026, today Thursday the 19th,
 * sessions every Thursday at 17:00 (50 min), most past days rated.
 */
internal object CalendarPreviewData {
    val today: LocalDate = LocalDate.of(2026, 3, 19)
    private val month = YearMonth.from(today)

    private val faces: Map<Int, Int> =
        mapOf(
            2 to 3,
            3 to 2,
            5 to 4,
            6 to 4,
            7 to 5,
            9 to 3,
            10 to 3,
            11 to 2,
            12 to 4,
            13 to 2,
            14 to 3,
            16 to 4,
            17 to 5,
            18 to 4,
            19 to 4,
        )

    private val todayFeelings = listOf(Feelings.CALM, Feelings.RELIEF, Feelings.TIREDNESS)
    private val visit = CalendarVisit(LocalTime.of(17, 0), durationMinutes = 50)

    /** [todayRated] `false` leaves today without a rating (the "Oceń dzień" action). */
    fun content(
        todayRated: Boolean = true,
        selected: LocalDate? = today,
    ): CalendarUiState.Content =
        CalendarUiState.Content(
            month = month,
            days =
                (1..month.lengthOfMonth()).map { dayOfMonth ->
                    val date = month.atDay(dayOfMonth)
                    val rated = date != today || todayRated
                    CalendarDay(
                        date = date,
                        face = faces[dayOfMonth]?.takeIf { rated },
                        feelings = if (date == today && todayRated) todayFeelings else emptyList(),
                        visits = if (date.dayOfWeek == DayOfWeek.THURSDAY) listOf(visit) else emptyList(),
                        isToday = date == today,
                        isFuture = date.isAfter(today),
                    )
                },
            selected = selected,
            canGoBack = true,
            canGoForward = true,
            canRateToday = !todayRated,
        )
}
