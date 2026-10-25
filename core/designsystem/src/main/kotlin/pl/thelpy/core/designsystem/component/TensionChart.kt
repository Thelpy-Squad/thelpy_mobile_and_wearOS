package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C11 tension chart (SPEC §4): bars colored on the tension scale (`tensionCalm` → `tensionNeutral` → `tensionHigh`),
 * a `textSecondary` line through the bar tops and an `accent` marker at [markerIndex]. Stress is information, not an
 * alarm: no `error` color, no numbers (no HR/HRV values), only relative tension.
 *
 * Screen readers get one content description that summarises the data in words (before / at / after the moment).
 *
 * @param series tension values in `0..1` (values outside are clamped), oldest first; the window spans −15…+15 min.
 * @param muted per value: `true` draws that bar in `outline` instead of the tension scale (a less certain reading, e.g.
 *   the wrist moved; D-086). Shorter than [series] or empty = nothing muted.
 * @param markerIndex index of the moment in [series]; `null` draws no marker (the summary then uses the middle).
 * @param showAxis shows the "−15 min · moment · +15 min" axis and the taller chart; `false` = compact (cards).
 * @param timeLabel time of the moment (e.g. "14:32"), shown in the axis center and read in the description.
 */
@Composable
public fun TensionChart(
    series: List<Float>,
    modifier: Modifier = Modifier,
    muted: List<Boolean> = emptyList(),
    markerIndex: Int? = null,
    showAxis: Boolean = true,
    timeLabel: String? = null,
) {
    val colors = ThelpyTheme.colors
    val description = tensionChartDescription(series, markerIndex, timeLabel)
    Column(modifier = modifier.clearAndSetSemantics { contentDescription = description }) {
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(if (showAxis) ChartHeight else CompactChartHeight),
        ) {
            drawTension(series = series, muted = muted, markerIndex = markerIndex, colors = colors)
        }
        if (showAxis) {
            TensionAxis(timeLabel = timeLabel)
        }
    }
}

@Composable
private fun TensionAxis(timeLabel: String?) {
    val style = ThelpyTheme.typography.caption
    val color = ThelpyTheme.colors.textSecondary
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = ThelpyTheme.spacing.xs),
    ) {
        Text(
            text = stringResource(R.string.ds_tension_axis_before),
            style = style,
            color = color,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = timeLabel ?: stringResource(R.string.ds_tension_axis_moment),
            style = style,
            color = color,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.ds_tension_axis_after),
            style = style,
            color = color,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Relative tension level used in the spoken summary (never alarm wording). */
internal enum class TensionLevel { Low, Mid, High }

/** Level of a tension value in `0..1`: thirds of the scale. */
internal fun tensionLevel(value: Float): TensionLevel =
    when {
        value < LOW_UPPER_BOUND -> TensionLevel.Low
        value < MID_UPPER_BOUND -> TensionLevel.Mid
        else -> TensionLevel.High
    }

/** Spoken summary of a series: mean level before the moment, the level at it and the mean level after it. */
internal data class TensionSummary(
    val before: TensionLevel?,
    val at: TensionLevel?,
    val after: TensionLevel?,
)

/** `null` for an empty [series]; without a valid [markerIndex] the middle sample is the moment. */
internal fun tensionSummary(
    series: List<Float>,
    markerIndex: Int?,
): TensionSummary? {
    if (series.isEmpty()) return null
    val values = series.map { it.coerceIn(0f, 1f) }
    val moment = markerIndex?.takeIf { it in values.indices } ?: (values.size / 2)
    val before = values.subList(0, moment)
    val after = values.subList(moment + 1, values.size)
    return TensionSummary(
        before = before.takeIf { it.isNotEmpty() }?.let { tensionLevel(it.average().toFloat()) },
        at = tensionLevel(values[moment]),
        after = after.takeIf { it.isNotEmpty() }?.let { tensionLevel(it.average().toFloat()) },
    )
}

/** Bar color for a tension value: calm → neutral over the lower half, neutral → high over the upper half. */
internal fun tensionColor(
    value: Float,
    colors: ThelpyColors,
): Color {
    val v = value.coerceIn(0f, 1f)
    return if (v <= HALF) {
        lerp(colors.tensionCalm, colors.tensionNeutral, v / HALF)
    } else {
        lerp(colors.tensionNeutral, colors.tensionHigh, (v - HALF) / HALF)
    }
}

@Composable
private fun tensionChartDescription(
    series: List<Float>,
    markerIndex: Int?,
    timeLabel: String?,
): String {
    val summary = tensionSummary(series, markerIndex) ?: return stringResource(R.string.ds_tension_chart_cd_empty)
    val before = tensionLevelLabel(summary.before)
    val at = tensionLevelLabel(summary.at)
    val after = tensionLevelLabel(summary.after)
    return if (timeLabel != null) {
        stringResource(R.string.ds_tension_chart_cd_time, timeLabel, before, at, after)
    } else {
        stringResource(R.string.ds_tension_chart_cd, before, at, after)
    }
}

@Composable
private fun tensionLevelLabel(level: TensionLevel?): String =
    stringResource(
        when (level) {
            TensionLevel.Low -> R.string.ds_tension_level_low
            TensionLevel.Mid -> R.string.ds_tension_level_mid
            TensionLevel.High -> R.string.ds_tension_level_high
            null -> R.string.ds_tension_level_none
        },
    )

private fun DrawScope.drawTension(
    series: List<Float>,
    muted: List<Boolean>,
    markerIndex: Int?,
    colors: ThelpyColors,
) {
    val baselineWidth = BaselineWidth.toPx()
    drawLine(
        color = colors.outline,
        start = Offset(0f, size.height - baselineWidth / 2),
        end = Offset(size.width, size.height - baselineWidth / 2),
        strokeWidth = baselineWidth,
    )
    if (series.isEmpty()) return

    val count = series.size
    val gap = BarGap.toPx()
    val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
    val topInset = MarkerDotRadius.toPx() + LineWidth.toPx()
    val drawHeight = size.height - baselineWidth - topInset
    val minBar = MinBarHeight.toPx()
    val radius = minOf(barWidth / 2, MaxBarRadius.toPx())
    val tops =
        series.mapIndexed { index, raw ->
            val value = raw.coerceIn(0f, 1f)
            val barHeight = (value * drawHeight).coerceAtLeast(minBar)
            val left = index * (barWidth + gap)
            val top = size.height - baselineWidth - barHeight
            drawRoundRect(
                color = if (muted.getOrElse(index) { false }) colors.outline else tensionColor(value, colors),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(radius, radius),
            )
            Offset(left + barWidth / 2, top)
        }

    if (tops.size > 1) {
        val path =
            Path().apply {
                moveTo(tops.first().x, tops.first().y)
                tops.drop(1).forEach { lineTo(it.x, it.y) }
            }
        drawPath(
            path = path,
            color = colors.textSecondary,
            style = Stroke(width = LineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    val marker = markerIndex?.takeIf { it in tops.indices } ?: return
    val point = tops[marker]
    drawLine(
        color = colors.accent,
        start = Offset(point.x, 0f),
        end = Offset(point.x, size.height - baselineWidth),
        strokeWidth = MarkerWidth.toPx(),
        cap = StrokeCap.Round,
    )
    drawCircle(color = colors.accent, radius = MarkerDotRadius.toPx(), center = point)
}

private const val LOW_UPPER_BOUND = 1f / 3f
private const val MID_UPPER_BOUND = 2f / 3f
private const val HALF = 0.5f

// Chart metrics: component-intrinsic sizes that have no SPEC token.
private val ChartHeight = 112.dp
private val CompactChartHeight = 48.dp
private val BarGap = 2.dp
private val MinBarHeight = 2.dp
private val MaxBarRadius = 3.dp
private val LineWidth = 1.5.dp
private val BaselineWidth = 1.dp
private val MarkerWidth = 2.dp
private val MarkerDotRadius = 4.dp

/** 31 samples (one per minute, −15…+15 min) rising towards the moment and settling afterwards. */
internal val SampleTensionSeries: List<Float> =
    listOf(
        0.18f,
        0.2f,
        0.17f,
        0.22f,
        0.25f,
        0.23f,
        0.28f,
        0.3f,
        0.34f,
        0.38f,
        0.42f,
        0.5f,
        0.58f,
        0.66f,
        0.74f,
        0.82f,
        0.78f,
        0.7f,
        0.62f,
        0.55f,
        0.5f,
        0.44f,
        0.4f,
        0.36f,
        0.33f,
        0.3f,
        0.28f,
        0.27f,
        0.25f,
        0.24f,
        0.22f,
    )

/** The wrist moved for 8 minutes after the moment: those bars are muted. */
internal val SampleMutedTension: List<Boolean> = List(SampleTensionSeries.size) { it in 16..23 }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun TensionChartPreview() {
    ThelpyPreviewBackdrop {
        TensionChart(series = SampleTensionSeries, markerIndex = 15, timeLabel = "14:32")
        TensionChart(series = SampleTensionSeries, markerIndex = 15, showAxis = false)
        TensionChart(series = SampleTensionSeries, muted = SampleMutedTension, markerIndex = 15, timeLabel = "14:32")
    }
}
