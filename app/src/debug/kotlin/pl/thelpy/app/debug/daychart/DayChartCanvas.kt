@file:Suppress("TooManyFunctions") // The drawing is one pass over the panels, each a small function.

package pl.thelpy.app.debug.daychart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import pl.thelpy.app.R
import pl.thelpy.app.debug.model.ModelFilters
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import kotlin.math.max
import kotlin.math.min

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
 * horizontal
 * drag pans the zoom window (drag right = earlier).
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
                .semantics { contentDescription = description }
                .pointerInput(data, mode, windowStartMs) {
                    detectTapGestures { offset ->
                        val layout = ChartLayout(this, size.width.toFloat(), visible)
                        chartTapEvent(layout, data, mode, offset)?.let(onEvent)
                    }
                }.pointerInput(mode, windowStartMs) {
                    if (mode == ChartMode.ZOOM) {
                        var origin = windowStartMs
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                origin = windowStartMs
                                total = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                total += dragAmount
                                val msPerPixel = ChartLayout(this, size.width.toFloat(), visible).msPerPixel()
                                onEvent(DayChartEvent.PanWindow(origin - (total * msPerPixel).toLong()))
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
private fun chartTapEvent(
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

/** The stretches without a worn watch and off the wrist, over every panel; a gap of no data stays blank. */
private fun DrawScope.drawShading(p: ChartPaint) {
    val top = p.layout.hr.captionY
    val bottom = p.layout.lanes.bottom
    p.data.notWorn.forEach { span ->
        fillSpan(p, span, top, bottom, p.colors.outline.copy(alpha = NOT_WORN_SHADE_ALPHA))
    }
    p.data.offWrist.forEach { span ->
        fillSpan(p, span, top, bottom, p.colors.surfaceMuted)
    }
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

private fun DrawScope.drawHeartRate(p: ChartPaint) {
    val panel = p.layout.hr
    drawBaseline(p, panel)
    if (p.data.hrCount == 0) {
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
    val path = seriesPath(p.series.heartRate, p.layout) { p.layout.y(it, range, panel) }
    drawPath(path, p.colors.secondary, style = Stroke(width = LINE_WIDTH_DP.dp.toPx()))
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
    val path = seriesPath(p.series.probability, p.layout) { p.layout.y(it, range, panel) }
    drawPath(path, p.colors.primary, style = Stroke(width = LINE_WIDTH_DP.dp.toPx()))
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

/** Hour labels: every third hour on the full day, every hour on the zoom with a tick every half hour between. */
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
        p.data.hourTicks
            .filter { it.tMs in layout.visible }
            .filterIndexed { index, _ -> zoom || index % THIRD_HOUR_LABEL == 0 }
    ticks.forEach { tick -> drawLabel(p, tick.label, layout.x(tick.tMs), labelY, Align.CENTER) }
}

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

/** The path of a series: connected neighbours only (see [Series]); a gap lifts the pen. */
private fun seriesPath(
    series: Series,
    layout: ChartLayout,
    y: (Double) -> Float,
): Path {
    val path = Path()
    var previous: Sample? = null
    for (sample in series.samples) {
        val value = sample.value
        if (value == null) {
            previous = null
            continue
        }
        val point = Offset(layout.x(sample.tMs), y(value))
        val before = previous
        if (before != null && sample.tMs - before.tMs == series.stepMs) {
            path.lineTo(point.x, point.y)
        } else {
            path.moveTo(point.x, point.y)
        }
        previous = sample
    }
    return path
}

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

private const val PROBABILITY_DIGITS = 2
