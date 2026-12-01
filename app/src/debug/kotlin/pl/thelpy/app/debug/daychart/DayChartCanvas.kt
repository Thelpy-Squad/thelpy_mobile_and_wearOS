@file:Suppress("TooManyFunctions") // The drawing is one pass over the panels, each a small function.

package pl.thelpy.app.debug.daychart

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.app.R
import pl.thelpy.app.debug.model.ModelFilters
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.Instant
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val HALF_HOUR_MS = 1_800_000L
private const val HOUR_MS = 3_600_000L
private const val LINE_WIDTH_DP = 2f
private const val HAIRLINE_WIDTH_DP = 1f
private const val DASH_DP = 6f
private const val AXIS_TICK_DP = 4f
private const val AXIS_LABEL_DP = 6f
private const val THIRD_HOUR_LABEL = 3
private const val SIGNAL_TICK_ALPHA = 0.6f
private const val PROBABILITY_MIN = 0.0
private const val PROBABILITY_MAX = 1.0
private const val PROBABILITY_DIGITS = 2

/** A line's isolated sample is drawn as a dot: the half line width plus this, in dp. */
private const val DOT_EXTRA_DP = 1f

/** The tag of the chart's canvas, for the UI tests. */
internal const val DAY_CHART_CANVAS_TAG: String = "day_chart_canvas"

/** The chart's panel captions, resolved in the composition (string resources are not read while drawing). */
internal data class ChartCaptions(
    val heartRate: String,
    val heartRateNone: String,
    val motion: String,
    val probability: String,
    val signals: String,
)

/**
 * The day chart: heart rate, motion, probability and the signal and survey lanes on one time axis, with the hour axis
 * under them. A tap on a marker selects it; a tap elsewhere zooms the full day to two hours around the tap; a
 * horizontal drag pans the zoom window (drag right = earlier).
 *
 * The gestures keep running while the data and the window change: they read the current values through
 * [rememberUpdatedState], so one drag moves the window for as long as the finger moves.
 */
@Composable
internal fun DayChartCanvas(
    data: DayChartData,
    mode: ChartMode,
    windowStartMs: Long,
    onEvent: (DayChartEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val labelStyle = ThelpyTheme.typography.bodySmall.copy(color = colors.textSecondary)
    val measurer = rememberTextMeasurer()
    val visible = visibleRange(data, mode, windowStartMs)
    val series = remember(data, mode, windowStartMs) { ChartSeries(data, mode, visible) }
    val currentData by rememberUpdatedState(data)
    val currentMode by rememberUpdatedState(mode)
    val currentStart by rememberUpdatedState(windowStartMs)
    val currentVisible by rememberUpdatedState(visible)
    val currentOnEvent by rememberUpdatedState(onEvent)
    val captions =
        ChartCaptions(
            heartRate = stringResource(R.string.debug_day_chart_panel_hr),
            heartRateNone = stringResource(R.string.debug_day_chart_panel_hr_none),
            motion = stringResource(R.string.debug_day_chart_panel_motion),
            probability =
                stringResource(
                    R.string.debug_day_chart_panel_probability,
                    dayChartDecimal(MODEL_THRESHOLD, PROBABILITY_DIGITS),
                ),
            signals = stringResource(R.string.debug_day_chart_panel_signals),
        )
    val description =
        stringResource(
            R.string.debug_day_chart_canvas,
            dayChartDate(data.day),
            data.verdictCount,
            data.hrCount,
            data.signals.size,
            data.surveys.size,
        )
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .height(DAY_CHART_HEIGHT)
                .testTag(DAY_CHART_CANVAS_TAG)
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val layout = ChartLayout(this, size.width.toFloat(), currentVisible)
                        chartTapEvent(layout, currentData, currentMode, offset)?.let(currentOnEvent)
                    }
                }.pointerInput(mode) {
                    if (mode == ChartMode.ZOOM) {
                        var origin = 0L
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                origin = currentStart
                                total = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                total += dragAmount
                                val msPerPixel = ChartLayout(this, size.width.toFloat(), currentVisible).msPerPixel()
                                currentOnEvent(DayChartEvent.PanWindow(origin - (total * msPerPixel).toLong()))
                            },
                        )
                    }
                },
    ) {
        val paint =
            ChartPaint(
                data = data,
                mode = mode,
                layout = ChartLayout(this, size.width, visible),
                series = series,
                colors = colors,
                label = labelStyle,
                measurer = measurer,
                captions = captions,
            )
        drawDayChart(paint)
    }
}

/** What the drawing needs, gathered once per frame. */
@Suppress("LongParameterList") // One value per input of the drawing pass.
private class ChartPaint(
    val data: DayChartData,
    val mode: ChartMode,
    val layout: ChartLayout,
    val series: ChartSeries,
    val colors: ThelpyColors,
    val label: TextStyle,
    val measurer: TextMeasurer,
    val captions: ChartCaptions,
)

/**
 * The event of a tap at [offset]: the nearest marker of the lane it is in, else a zoom to two hours around the tap on
 * the full day. `null` for a tap on the zoomed chart away from the markers.
 */
internal fun chartTapEvent(
    layout: ChartLayout,
    data: DayChartData,
    mode: ChartMode,
    offset: Offset,
): DayChartEvent? {
    val tMs = layout.tAt(offset.x)
    val tolerance = layout.tapToleranceMs()
    val lanes = layout.lanes
    val marker: DayChartEvent? =
        when {
            offset.y < lanes.top || offset.y > lanes.bottom -> {
                null
            }

            offset.y < lanes.middle -> {
                val signals = data.signals.filter { it.t.toEpochMilli() in layout.visible }
                nearestMarker(signals.map { it.t.toEpochMilli() }, tMs, tolerance)
                    ?.let { DayChartEvent.SelectSignal(signals[it].t) }
            }

            else -> {
                val surveys = data.surveys.filter { it.tMs in layout.visible }
                nearestMarker(surveys.map { it.tMs }, tMs, tolerance)
                    ?.let { DayChartEvent.SelectSurvey(surveys[it].id) }
            }
        }
    return marker ?: if (mode == ChartMode.FULL_DAY) DayChartEvent.ZoomAt(tMs) else null
}

private fun DrawScope.drawDayChart(p: ChartPaint) {
    drawShading(p)
    drawCaptions(p)
    drawHeartRate(p)
    drawMotion(p)
    drawProbability(p)
    drawLanes(p)
    drawAxis(p)
}

/** The stretches without a worn watch (hatched) and off the wrist (filled), in the shade bands; no data stays blank. */
private fun DrawScope.drawShading(p: ChartPaint) {
    p.layout.shadeBands.forEach { (top, bottom) ->
        p.data.notWorn.forEach { span -> hatchSpan(p, span, top, bottom) }
        p.data.offWrist.forEach { span ->
            fillSpan(p, span, top, bottom, p.colors.secondary.copy(alpha = OFF_WRIST_SHADE_ALPHA))
        }
    }
}

private fun DrawScope.hatchSpan(
    p: ChartPaint,
    span: TimeSpan,
    top: Float,
    bottom: Float,
) {
    val left = max(p.layout.left, p.layout.x(span.startMs))
    val right = min(p.layout.right, p.layout.x(span.endMs))
    if (right > left) drawHatching(left, top, right, bottom, p.colors.outlineStrong.copy(alpha = NOT_WORN_HATCH_ALPHA))
}

private fun DrawScope.fillSpan(
    p: ChartPaint,
    span: TimeSpan,
    top: Float,
    bottom: Float,
    color: Color,
) {
    val left = max(p.layout.left, p.layout.x(span.startMs))
    val right = min(p.layout.right, p.layout.x(span.endMs))
    if (right > left) drawRect(color, Offset(left, top), Size(right - left, bottom - top))
}

/**
 * Diagonal hatching over the box from ([left], [top]) to ([right], [bottom]): thin lines [HATCH_SPACING_DP] apart,
 * clipped to the box. The not-worn shade of the chart, and of its legend swatch.
 */
internal fun DrawScope.drawHatching(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    color: Color,
) {
    val height = bottom - top
    val spacing = HATCH_SPACING_DP.dp.toPx()
    val width = HAIRLINE_WIDTH_DP.dp.toPx()
    clipRect(left, top, right, bottom) {
        var x = left - height
        while (x < right) {
            drawLine(color, Offset(x, bottom), Offset(x + height, top), strokeWidth = width)
            x += spacing
        }
    }
}

private fun DrawScope.drawCaptions(p: ChartPaint) {
    val layout = p.layout
    drawPanelLabel(p, p.captions.heartRate, layout.hr.captionY)
    drawPanelLabel(p, p.captions.motion, layout.motion.captionY)
    drawPanelLabel(p, p.captions.probability, layout.probability.captionY)
    drawPanelLabel(p, p.captions.signals, layout.lanes.captionY)
}

private fun DrawScope.drawPanelLabel(
    p: ChartPaint,
    text: String,
    y: Float,
) {
    drawLabel(p, text, p.layout.left, y, Align.START)
}

/** The heart-rate line, with its scale; without a heart rate in the visible range, only the caption that says so. */
private fun DrawScope.drawHeartRate(p: ChartPaint) {
    val panel = p.layout.hr
    drawBaseline(p, panel)
    if (p.series.points.none { it.hrBpm != null }) {
        drawLabel(
            p,
            p.captions.heartRateNone,
            (p.layout.left + p.layout.right) / 2f,
            panel.middle - captionOffset(p),
            Align.CENTER,
        )
        return
    }
    val range = heartRateRange(p.series.points)
    drawSeries(p, p.series.heartRate, p.colors.secondary) { p.layout.y(it, range, panel) }
    drawLabel(p, range.max.toInt().toString(), p.layout.left - AXIS_LABEL_DP.dp.toPx(), panel.top, Align.END)
    drawLabel(
        p,
        range.min.toInt().toString(),
        p.layout.left - AXIS_LABEL_DP.dp.toPx(),
        panel.bottom - captionOffset(p),
        Align.END,
    )
}

private fun DrawScope.drawMotion(p: ChartPaint) {
    val panel = p.layout.motion
    drawBaseline(p, panel)
    val scale = motionScaleMax(p.series.points)
    p.series.motionBars.forEach { bar ->
        val left = max(p.layout.left, p.layout.x(bar.startMs))
        val right = min(p.layout.right, p.layout.x(bar.endMs))
        if (right >= left) {
            val height = (min(bar.value, scale) / scale * panel.height).toFloat()
            drawRect(p.colors.outlineStrong, Offset(left, panel.bottom - height), Size(max(right - left, 1f), height))
        }
    }
    drawLabel(p, scale.roundToInt().toString(), p.layout.left - AXIS_LABEL_DP.dp.toPx(), panel.top, Align.END)
    val thresholdY = panel.bottom - (ModelFilters.MOTION_THRESHOLD / scale * panel.height).toFloat()
    drawDashedLine(p, thresholdY, p.colors.textSecondary)
}

private fun DrawScope.drawProbability(p: ChartPaint) {
    val panel = p.layout.probability
    drawBaseline(p, panel)
    val range = ValueRange(PROBABILITY_MIN, PROBABILITY_MAX)
    p.data.signals.filter { it.t.toEpochMilli() in p.layout.visible }.forEach { signal ->
        val x = p.layout.x(signal.t.toEpochMilli())
        drawLine(
            color = p.colors.accent.copy(alpha = SIGNAL_TICK_ALPHA),
            start = Offset(x, panel.top),
            end = Offset(x, panel.bottom),
            strokeWidth = HAIRLINE_WIDTH_DP.dp.toPx(),
        )
    }
    drawSeries(p, p.series.probability, p.colors.primary) { p.layout.y(it, range, panel) }
    drawLabel(p, PROBABILITY_MAX.toInt().toString(), p.layout.left - AXIS_LABEL_DP.dp.toPx(), panel.top, Align.END)
    drawLabel(
        p,
        PROBABILITY_MIN.toInt().toString(),
        p.layout.left - AXIS_LABEL_DP.dp.toPx(),
        panel.bottom - captionOffset(p),
        Align.END,
    )
    val thresholdY = p.layout.y(MODEL_THRESHOLD, range, panel)
    drawDashedLine(p, thresholdY, p.colors.textSecondary)
}

/** The signal lane (top half: filled when it passed all filters, hollow otherwise) and the survey lane. */
private fun DrawScope.drawLanes(p: ChartPaint) {
    val lanes = p.layout.lanes
    drawBaseline(p, lanes)
    val signalY = (lanes.top + lanes.middle) / 2f
    val surveyY = (lanes.middle + lanes.bottom) / 2f
    val radius = p.layout.markerRadius
    val stroke = Stroke(width = HAIRLINE_WIDTH_DP.dp.toPx() * 1.5f)
    p.data.signals.filter { it.t.toEpochMilli() in p.layout.visible }.forEach { signal ->
        val center = Offset(p.layout.x(signal.t.toEpochMilli()), signalY)
        val passed = signal.persistence && signal.mutePersistence && signal.mutePersistenceCooldown
        if (passed) {
            drawCircle(p.colors.accent, radius, center)
        } else {
            drawCircle(p.colors.accent, radius, center, style = stroke)
        }
    }
    p.data.surveys.filter { it.tMs in p.layout.visible }.forEach { survey ->
        val center = Offset(p.layout.x(survey.tMs), surveyY)
        if (survey.answered) {
            drawCircle(p.colors.textPrimary, radius, center)
        } else {
            drawCircle(p.colors.textPrimary, radius, center, style = stroke)
        }
    }
}

/**
 * Hour labels: the hours that are a multiple of three on the full day, every hour on the zoom with a tick every half
 * hour between. The hour is read from the time, so a 25 h day's two 02:xx ticks are told apart.
 */
private fun DrawScope.drawAxis(p: ChartPaint) {
    val layout = p.layout
    val tickLength = AXIS_TICK_DP.dp.toPx()
    val labelY = layout.axisTop + AXIS_LABEL_DP.dp.toPx()
    val zoom = p.mode == ChartMode.ZOOM
    if (zoom) {
        var mark = (layout.visible.startMs + HALF_HOUR_MS - 1) / HALF_HOUR_MS * HALF_HOUR_MS
        while (mark < layout.visible.endMs) {
            if (mark % HOUR_MS != 0L) {
                val x = layout.x(mark)
                drawLine(p.colors.outline, Offset(x, layout.axisTop), Offset(x, layout.axisTop + tickLength), 1f)
            }
            mark += HALF_HOUR_MS
        }
    }
    val ticks =
        p.data.hourTicks.filter { tick ->
            tick.tMs in layout.visible && (zoom || localHour(tick.tMs) % THIRD_HOUR_LABEL == 0)
        }
    ticks.forEach { tick -> drawLabel(p, tick.label, layout.x(tick.tMs), labelY, Align.CENTER) }
}

/** The hour of the Warsaw wall clock at [tMs]: 0 to 23. */
private fun localHour(tMs: Long): Int = Instant.ofEpochMilli(tMs).atZone(WARSAW_ZONE).hour

/**
 * A line at [y] across the plot, dashed: the mute threshold on the motion bars, the model threshold on the probability.
 */
private fun DrawScope.drawDashedLine(
    p: ChartPaint,
    y: Float,
    color: Color,
) {
    val dash = DASH_DP.dp.toPx()
    drawLine(
        color = color,
        start = Offset(p.layout.left, y),
        end = Offset(p.layout.right, y),
        strokeWidth = HAIRLINE_WIDTH_DP.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
    )
}

private fun DrawScope.drawBaseline(
    p: ChartPaint,
    panel: ChartPanel,
) {
    drawLine(
        color = p.colors.outline,
        start = Offset(p.layout.left, panel.bottom),
        end = Offset(p.layout.right, panel.bottom),
        strokeWidth = HAIRLINE_WIDTH_DP.dp.toPx(),
    )
}

/**
 * A line series: neighbours that both have a value and are one step apart are joined, a gap lifts the pen, and a sample
 * joined to neither neighbour is a dot (so a lone verdict, bucket or day still shows).
 */
private fun DrawScope.drawSeries(
    p: ChartPaint,
    series: Series,
    color: Color,
    y: (Double) -> Float,
) {
    val path = Path()
    val dotRadius = (LINE_WIDTH_DP / 2f + DOT_EXTRA_DP).dp.toPx()
    val samples = series.samples
    for ((index, sample) in samples.withIndex()) {
        val value = sample.value
        if (value == null) continue
        val point = Offset(p.layout.x(sample.tMs), y(value))
        val joinedBefore = index > 0 && joined(samples[index - 1], sample, series.stepMs)
        val joinedAfter = index < samples.lastIndex && joined(sample, samples[index + 1], series.stepMs)
        if (joinedBefore) path.lineTo(point.x, point.y) else path.moveTo(point.x, point.y)
        if (!joinedBefore && !joinedAfter) drawCircle(color, radius = dotRadius, center = point)
    }
    drawPath(path, color, style = Stroke(width = LINE_WIDTH_DP.dp.toPx()))
}

/** Whether [before] and [after] are both valued and exactly [stepMs] apart. */
private fun joined(
    before: Sample,
    after: Sample,
    stepMs: Long,
): Boolean = before.value != null && after.value != null && after.tMs - before.tMs == stepMs

private enum class Align { START, CENTER, END }

private fun DrawScope.drawLabel(
    p: ChartPaint,
    text: String,
    x: Float,
    y: Float,
    align: Align,
) {
    val result = p.measurer.measure(text = text, style = p.label)
    val left =
        when (align) {
            Align.START -> x
            Align.CENTER -> x - result.size.width / 2f
            Align.END -> x - result.size.width
        }
    drawText(result, topLeft = Offset(left, y))
}

/** Half a caption height: the offset that puts a label's text on the centre of a band. */
private fun captionOffset(p: ChartPaint): Float = p.layout.captionHeight / 2f

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DayChartCanvasPreview() {
    val data = sampleDayChartData()
    ThelpyTheme {
        DayChartCanvas(data = data, mode = ChartMode.FULL_DAY, windowStartMs = data.startMs, onEvent = {})
    }
}
