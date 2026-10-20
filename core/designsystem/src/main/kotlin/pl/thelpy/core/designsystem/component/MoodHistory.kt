package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * One day of [MoodHistory].
 *
 * @param label short label under the day ("pn", "12").
 * @param face rating 1–5 (FaceScale value), `null` = no rating that day.
 * @param accessibilityLabel how a screen reader names the day ("poniedziałek 2 marca"); defaults to [label].
 */
@Immutable
public data class DayMood(
    val label: String,
    val face: Int?,
    val accessibilityLabel: String = label,
) {
    init {
        require(face == null || face in FACE_RANGE) { "face must be in $FACE_RANGE or null, was $face" }
    }
}

/** [MoodHistory] layout: one row of 7 days, or a 7-column grid of ~30 days. */
public enum class MoodHistoryMode { Week, Month }

/**
 * C09 mood history (SPEC §4): one small face per rated day (single `primary` color, the shape carries the value), a
 * small dot for a day without rating. No trends, no scores. Screen readers get one content description that
 * summarises the data in words.
 */
@Composable
public fun MoodHistory(
    days: List<DayMood>,
    modifier: Modifier = Modifier,
    mode: MoodHistoryMode = MoodHistoryMode.Week,
) {
    val description = moodHistoryDescription(days, mode)
    val glyphSize = if (mode == MoodHistoryMode.Week) WeekGlyphSize else MonthGlyphSize
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
    ) {
        days.chunked(DAYS_PER_ROW).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    MoodDay(day = day, glyphSize = glyphSize, modifier = Modifier.weight(1f))
                }
                repeat(DAYS_PER_ROW - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MoodDay(
    day: DayMood,
    glyphSize: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
    ) {
        Canvas(modifier = Modifier.size(glyphSize)) { drawMoodGlyph(day.face, colors) }
        Text(
            text = day.label,
            style = ThelpyTheme.typography.caption,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

/** Face for a rating (mouth curves from frown at 1 to smile at 5) or a small dot for "no rating". */
private fun DrawScope.drawMoodGlyph(
    face: Int?,
    colors: ThelpyColors,
) {
    val unit = size.minDimension
    if (face == null) {
        drawCircle(color = colors.outlineStrong, radius = unit * EMPTY_DOT_RATIO)
        return
    }
    val stroke = unit * STROKE_RATIO
    drawCircle(color = colors.primaryContainer, radius = unit / 2)
    drawCircle(color = colors.primary, radius = unit / 2 - stroke / 2, style = Stroke(width = stroke))
    val eyeY = unit * EYE_Y
    drawCircle(color = colors.primary, radius = unit * EYE_RADIUS, center = Offset(unit * EYE_X, eyeY))
    drawCircle(color = colors.primary, radius = unit * EYE_RADIUS, center = Offset(unit * (1 - EYE_X), eyeY))
    val curve = (face - NEUTRAL_FACE) * unit * MOUTH_CURVE_STEP
    val mouthY = unit * MOUTH_Y - curve / 2
    val mouth =
        Path().apply {
            moveTo(unit * MOUTH_X, mouthY)
            quadraticTo(unit / 2, mouthY + curve * 2, unit * (1 - MOUTH_X), mouthY)
        }
    drawPath(path = mouth, color = colors.primary, style = Stroke(width = stroke, cap = StrokeCap.Round))
}

@Composable
private fun moodHistoryDescription(
    days: List<DayMood>,
    mode: MoodHistoryMode,
): String {
    val rated = days.count { it.face != null }
    if (rated == 0) return stringResource(R.string.mood_history_cd_empty)
    val faceLabels = FACE_RANGE.associateWith { faceLabel(it) }
    val noRating = stringResource(R.string.mood_no_rating)
    val details =
        when (mode) {
            MoodHistoryMode.Week -> {
                days
                    .map { day ->
                        stringResource(
                            R.string.mood_history_cd_day,
                            day.accessibilityLabel,
                            day.face?.let { faceLabels.getValue(it) } ?: noRating,
                        )
                    }.joinToString(separator = ", ")
            }

            MoodHistoryMode.Month -> {
                moodCounts(days)
                    .map { (face, count) ->
                        stringResource(R.string.mood_history_cd_count, faceLabels.getValue(face), count)
                    }.joinToString(separator = ", ")
            }
        }
    return stringResource(R.string.mood_history_cd, rated, days.size, details)
}

/** How many days have each rating, ordered from 1 to 5, ratings that never occur omitted. */
internal fun moodCounts(days: List<DayMood>): Map<Int, Int> =
    days
        .mapNotNull { it.face }
        .groupingBy { it }
        .eachCount()
        .toSortedMap()

@Composable
private fun faceLabel(face: Int): String =
    stringResource(
        when (face) {
            1 -> R.string.mood_face_1
            2 -> R.string.mood_face_2
            3 -> R.string.mood_face_3
            4 -> R.string.mood_face_4
            else -> R.string.mood_face_5
        },
    )

private val FACE_RANGE = 1..5
private const val NEUTRAL_FACE = 3
private const val DAYS_PER_ROW = 7

// Glyph geometry as fractions of the glyph size.
private const val EMPTY_DOT_RATIO = 0.12f
private const val STROKE_RATIO = 0.07f
private const val EYE_X = 0.35f
private const val EYE_Y = 0.4f
private const val EYE_RADIUS = 0.055f
private const val MOUTH_X = 0.3f
private const val MOUTH_Y = 0.66f
private const val MOUTH_CURVE_STEP = 0.06f

// Glyph sizes: component-intrinsic, no SPEC token.
private val WeekGlyphSize = 32.dp
private val MonthGlyphSize = 24.dp

/** Last 7 days of the debug seed (SPEC §9.2: faces 3, 2, none, 4, 4, 5) plus today without a rating. */
internal val SampleWeekMoods: List<DayMood> =
    listOf(
        DayMood("czw", 3, "czwartek"),
        DayMood("pt", 2, "piątek"),
        DayMood("sob", null, "sobota"),
        DayMood("nd", 4, "niedziela"),
        DayMood("pn", 4, "poniedziałek"),
        DayMood("wt", 5, "wtorek"),
        DayMood("śr", null, "środa"),
    )

/** 30 days with a few gaps. */
internal val SampleMonthMoods: List<DayMood> =
    listOf(
        3,
        5,
        2,
        null,
        1,
        3,
        5,
        null,
        4,
        1,
        3,
        null,
        2,
        4,
        1,
        null,
        5,
        2,
        4,
        null,
        3,
        5,
        2,
        null,
        1,
        3,
        5,
        null,
        4,
        1,
    ).mapIndexed { index, face ->
        val day = index + 1
        DayMood(label = day.toString(), face = face, accessibilityLabel = "$day dzień")
    }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MoodHistoryPreview() {
    ThelpyPreviewBackdrop {
        MoodHistory(days = SampleWeekMoods)
        MoodHistory(days = SampleMonthMoods, mode = MoodHistoryMode.Month)
    }
}
