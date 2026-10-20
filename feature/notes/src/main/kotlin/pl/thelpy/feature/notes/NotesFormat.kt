package pl.thelpy.feature.notes

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The UI is Polish only (CLAUDE.md), so dates follow Polish rules whatever the device locale. */
private val POLISH: Locale = Locale.forLanguageTag("pl-PL")

// "5 marca": the format (genitive) month form, as in a Polish date.
private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", POLISH)
private val DAY_MONTH_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", POLISH)
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH)

/** "5 marca" ("5 marca 2025" outside the year of [today]). */
internal fun formatDayMonth(
    date: LocalDate,
    today: LocalDate,
): String = if (date.year == today.year) DAY_MONTH.format(date) else DAY_MONTH_YEAR.format(date)

/** "5 marca 2026". */
internal fun formatDate(date: LocalDate): String = DAY_MONTH_YEAR.format(date)

/** "17:00". */
internal fun formatTime(time: LocalTime): String = TIME.format(time)
