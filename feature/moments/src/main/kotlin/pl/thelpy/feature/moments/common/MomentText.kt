package pl.thelpy.feature.moments.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.thelpy.core.designsystem.component.MomentCardSource
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.feature.moments.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val POLISH: Locale = Locale.forLanguageTag("pl-PL")
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH)

// "środa, 4 marca": the format (genitive) month form, as in a Polish date.
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", POLISH)

/** "14:32". */
internal fun formatTime(time: LocalTime): String = TIME_FORMAT.format(time)

/** "Dziś", "Wczoraj" or "środa, 4 marca". */
@Composable
internal fun dayLabel(
    date: LocalDate,
    today: LocalDate,
): String =
    when (date) {
        today -> stringResource(R.string.moments_day_today)
        today.minusDays(1) -> stringResource(R.string.moments_day_yesterday)
        else -> DAY_FORMAT.format(date)
    }

/** "Dziś, 14:32". */
@Composable
internal fun dayTimeLabel(
    date: LocalDate,
    time: LocalTime,
    today: LocalDate,
): String = stringResource(R.string.moments_day_time, dayLabel(date, today), formatTime(time))

/** Polish label of a feeling key (D-015); `null` for a key the app no longer knows (kept in data, not shown). */
@Composable
internal fun feelingLabel(key: String): String? = feelingLabelRes(key)?.let { stringResource(it) }

/** Labels of the known keys of [keys] (retired ones included, D-095), in the display order of [Feelings.known]. */
@Composable
internal fun feelingLabels(keys: Set<String>): List<String> =
    Feelings.known.filter { it in keys }.mapNotNull { feelingLabel(it) }

internal fun MomentSource.toCardSource(): MomentCardSource =
    when (this) {
        MomentSource.WATCH -> MomentCardSource.Watch
        MomentSource.MANUAL -> MomentCardSource.Manual
    }

@StringRes
private fun feelingLabelRes(key: String): Int? = FEELING_LABELS[key]

private val FEELING_LABELS: Map<String, Int> =
    mapOf(
        Feelings.CALM to R.string.moments_feeling_calm,
        Feelings.JOY to R.string.moments_feeling_joy,
        Feelings.RELIEF to R.string.moments_feeling_relief,
        Feelings.GRATITUDE to R.string.moments_feeling_gratitude,
        Feelings.CURIOSITY to R.string.moments_feeling_curiosity,
        Feelings.TIREDNESS to R.string.moments_feeling_tiredness,
        Feelings.SADNESS to R.string.moments_feeling_sadness,
        Feelings.LONELINESS to R.string.moments_feeling_loneliness,
        Feelings.INDIFFERENCE to R.string.moments_feeling_indifference,
        Feelings.SHAME to R.string.moments_feeling_shame,
        Feelings.UNEASE to R.string.moments_feeling_unease,
        Feelings.FEAR to R.string.moments_feeling_fear,
        Feelings.ANGER to R.string.moments_feeling_anger,
        Feelings.FRUSTRATION to R.string.moments_feeling_frustration,
        Feelings.OVERWHELM to R.string.moments_feeling_overwhelm,
        Feelings.ENERGY to R.string.moments_feeling_energy,
        Feelings.CONFIDENCE to R.string.moments_feeling_confidence,
        Feelings.PRIDE to R.string.moments_feeling_pride,
        Feelings.CLOSENESS to R.string.moments_feeling_closeness,
        Feelings.HOPE to R.string.moments_feeling_hope,
        Feelings.GUILT to R.string.moments_feeling_guilt,
    )
