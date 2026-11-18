package pl.thelpy.feature.calendar

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import pl.thelpy.core.model.Feelings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The UI is Polish only (CLAUDE.md), so dates follow Polish rules whatever the device locale. */
private val POLISH: Locale = Locale.forLanguageTag("pl-PL")

private val DAY_SPOKEN: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", POLISH)
private val DAY_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", POLISH)
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH)

/** "czwartek 5 marca" (how a screen reader names a day cell). */
internal fun formatSpokenDay(date: LocalDate): String = DAY_SPOKEN.format(date)

/** "Czwartek, 5 marca" (heading of the day details). */
internal fun formatDayTitle(date: LocalDate): String = DAY_TITLE.format(date).replaceFirstChar { it.titlecase(POLISH) }

/** "17:00". */
internal fun formatTime(time: LocalTime): String = TIME.format(time)

/** "Marzec 2026". */
@Composable
@ReadOnlyComposable
internal fun monthTitle(month: YearMonth): String =
    stringResource(R.string.calendar_month_title, stringResource(MONTH_NAMES[month.monthValue - 1]), month.year)

private val MONTH_NAMES: List<Int> =
    listOf(
        R.string.calendar_month_1,
        R.string.calendar_month_2,
        R.string.calendar_month_3,
        R.string.calendar_month_4,
        R.string.calendar_month_5,
        R.string.calendar_month_6,
        R.string.calendar_month_7,
        R.string.calendar_month_8,
        R.string.calendar_month_9,
        R.string.calendar_month_10,
        R.string.calendar_month_11,
        R.string.calendar_month_12,
    )

/** Short weekday header of the grid ("pn" … "nd"). */
@StringRes
internal fun dayShortLabelRes(day: DayOfWeek): Int =
    when (day) {
        DayOfWeek.MONDAY -> R.string.calendar_day_mon
        DayOfWeek.TUESDAY -> R.string.calendar_day_tue
        DayOfWeek.WEDNESDAY -> R.string.calendar_day_wed
        DayOfWeek.THURSDAY -> R.string.calendar_day_thu
        DayOfWeek.FRIDAY -> R.string.calendar_day_fri
        DayOfWeek.SATURDAY -> R.string.calendar_day_sat
        DayOfWeek.SUNDAY -> R.string.calendar_day_sun
    }

/** Labels of faces 1 (Bardzo trudny) … 5 (Dobry), as in the rating flow. */
private val FACE_LABELS: List<Int> =
    listOf(
        R.string.calendar_face_1,
        R.string.calendar_face_2,
        R.string.calendar_face_3,
        R.string.calendar_face_4,
        R.string.calendar_face_5,
    )

@StringRes
internal fun faceLabelRes(face: Int): Int = FACE_LABELS[(face - 1).coerceIn(FACE_LABELS.indices)]

/** `feeling_<key>` label of a known feeling key (D-015, retired ones included, D-095); `null` for unknown keys. */
@StringRes
internal fun feelingLabelRes(key: String): Int? = FeelingLabels[key]

private val FeelingLabels: Map<String, Int> =
    mapOf(
        Feelings.CALM to R.string.feeling_calm,
        Feelings.JOY to R.string.feeling_joy,
        Feelings.RELIEF to R.string.feeling_relief,
        Feelings.GRATITUDE to R.string.feeling_gratitude,
        Feelings.CURIOSITY to R.string.feeling_curiosity,
        Feelings.TIREDNESS to R.string.feeling_tiredness,
        Feelings.SADNESS to R.string.feeling_sadness,
        Feelings.LONELINESS to R.string.feeling_loneliness,
        Feelings.INDIFFERENCE to R.string.feeling_indifference,
        Feelings.SHAME to R.string.feeling_shame,
        Feelings.UNEASE to R.string.feeling_unease,
        Feelings.FEAR to R.string.feeling_fear,
        Feelings.ANGER to R.string.feeling_anger,
        Feelings.FRUSTRATION to R.string.feeling_frustration,
        Feelings.OVERWHELM to R.string.feeling_overwhelm,
        Feelings.ENERGY to R.string.feeling_energy,
        Feelings.CONFIDENCE to R.string.feeling_confidence,
        Feelings.PRIDE to R.string.feeling_pride,
        Feelings.CLOSENESS to R.string.feeling_closeness,
        Feelings.HOPE to R.string.feeling_hope,
        Feelings.GUILT to R.string.feeling_guilt,
    )

/** Label of [key]; an unknown key is shown as itself (the view model drops unknown keys before this). */
@Composable
@ReadOnlyComposable
internal fun feelingLabel(key: String): String = feelingLabelRes(key)?.let { stringResource(it) } ?: key
