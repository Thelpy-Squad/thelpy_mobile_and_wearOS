package pl.thelpy.feature.rating

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import pl.thelpy.core.designsystem.component.EmotionGroupLayout
import pl.thelpy.core.model.Feelings
import java.time.DayOfWeek

/**
 * Layout of the feelings step. Wrap since D-095: 20 feelings in two sections fit the screen without horizontal
 * scrolling; Rows (SPEC §4 C07) stays available. Both are covered by screenshot tests.
 */
internal const val FEELINGS_LAYOUT_WRAP: Boolean = true

internal val DefaultFeelingsLayout: EmotionGroupLayout =
    if (FEELINGS_LAYOUT_WRAP) EmotionGroupLayout.Wrap else EmotionGroupLayout.Rows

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

/** Label of [key]; an unknown key is shown as itself (it is never offered as a chip). */
@Composable
@ReadOnlyComposable
internal fun feelingLabel(key: String): String = feelingLabelRes(key)?.let { stringResource(it) } ?: key

/** Short day label under the week history ("pn" … "nd"). */
@StringRes
internal fun dayShortLabelRes(day: DayOfWeek): Int =
    when (day) {
        DayOfWeek.MONDAY -> R.string.rating_day_mon
        DayOfWeek.TUESDAY -> R.string.rating_day_tue
        DayOfWeek.WEDNESDAY -> R.string.rating_day_wed
        DayOfWeek.THURSDAY -> R.string.rating_day_thu
        DayOfWeek.FRIDAY -> R.string.rating_day_fri
        DayOfWeek.SATURDAY -> R.string.rating_day_sat
        DayOfWeek.SUNDAY -> R.string.rating_day_sun
    }
