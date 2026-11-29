package pl.thelpy.app.debug.daychart

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor

// Geometry and series of the day chart: the panels stacked on one time axis, the mapping from time to pixels (shared by
// the drawing and the taps), and the line and bar series of the visible range. Nothing here draws.

/** Total height of the chart: four panels with captions, their gaps, and the hour axis. */
internal val DAY_CHART_HEIGHT: Dp = 440.dp

/** The hatching of a not-worn stretch: the outline-strong colour at this alpha, its lines [HATCH_SPACING_DP] apart. */
internal const val NOT_WORN_HATCH_ALPHA: Float = 0.5f

/** The horizontal distance between two lines of the hatching. */
internal const val HATCH_SPACING_DP: Float = 6f

/** The shade of an off-wrist stretch: the secondary colour at this alpha, light but visible in both themes. */
internal const val OFF_WRIST_SHADE_ALPHA: Float = 0.18f

internal val CHART_GUTTER: Dp = 40.dp
internal val CHART_RIGHT_PAD: Dp = 8.dp
internal val CHART_CAPTION: Dp = 18.dp
internal val CHART_PANEL_GAP: Dp = 8.dp
internal val CHART_HR_HEIGHT: Dp = 96.dp
internal val CHART_MOTION_HEIGHT: Dp = 64.dp
internal val CHART_PROBABILITY_HEIGHT: Dp = 96.dp
internal val CHART_LANES_HEIGHT: Dp = 56.dp
internal val CHART_AXIS_HEIGHT: Dp = 24.dp
internal val CHART_MARKER_RADIUS: Dp = 5.dp
internal val CHART_TAP_TOLERANCE: Dp = 24.dp

/** One panel in pixels: its [captionY] (top of the caption) and the plot band from [top] to [bottom]. */
internal data class ChartPanel(
    val captionY: Float,
    val top: Float,
    val bottom: Float,
) {
    val height: Float get() = bottom - top
    val middle: Float get() = (top + bottom) / 2f
}

/**
 * The chart's pixels for a canvas [widthPx] wide, showing [visible] on the shared time axis. Panels stack top to
 * bottom:
 * heart rate, motion, probability, the signal and survey lanes, then the hour axis at [axisTop].
 */
internal class ChartLayout(
    density: Density,
    widthPx: Float,
    val visible: TimeSpan,
) {
    private val px: (Dp) -> Float = { density.run { it.toPx() } }
    private val captionPx = px(CHART_CAPTION)
    private val gapPx = px(CHART_PANEL_GAP)
    val left: Float = px(CHART_GUTTER)
    val right: Float = widthPx - px(CHART_RIGHT_PAD)
    val hr: ChartPanel = ChartPanel(0f, captionPx, captionPx + px(CHART_HR_HEIGHT))
    val motion: ChartPanel = nextPanel(hr, px(CHART_MOTION_HEIGHT))
    val probability: ChartPanel = nextPanel(motion, px(CHART_PROBABILITY_HEIGHT))
    val lanes: ChartPanel = nextPanel(probability, px(CHART_LANES_HEIGHT))
    val axisTop: Float = lanes.bottom + gapPx
    val axisHeight: Float = px(CHART_AXIS_HEIGHT)
    val captionHeight: Float = captionPx

    /**
     * The bands the shading covers, as (top, bottom) pixels: each panel's plot band down to the next caption. The shading
     * starts at the heart-rate panel and leaves every other caption clear.
     */
    val shadeBands: List<Pair<Float, Float>> =
        listOf(
            hr.top to motion.captionY,
            motion.top to probability.captionY,
            probability.top to lanes.captionY,
            lanes.top to lanes.bottom,
        )

    private val plotWidth: Float get() = right - left
    private val spanMs: Double = (visible.endMs - visible.startMs).toDouble()
    private val tapTolerancePx: Float = px(CHART_TAP_TOLERANCE)
    val markerRadius: Float = px(CHART_MARKER_RADIUS)

    /** The pixel x of time [tMs] on the visible range (outside the plot when the time is outside it). */
    fun x(tMs: Long): Float = left + ((tMs - visible.startMs) / spanMs * plotWidth).toFloat()

    /** The time under pixel [x]. */
    fun tAt(x: Float): Long = visible.startMs + ((x - left) / plotWidth * spanMs).toLong()

    /** How far a tap may be from a marker: [CHART_TAP_TOLERANCE] in time at this zoom. */
    fun tapToleranceMs(): Long = (tapTolerancePx / plotWidth * spanMs).toLong()

    /** Milliseconds per pixel of the plot: the drag of the zoom window turns pixels into time with it. */
    fun msPerPixel(): Double = spanMs / plotWidth

    /** The y of a value [value] in [range] inside [panel]; a value above the range sits at the top. */
    fun y(
        value: Double,
        range: ValueRange,
        panel: ChartPanel,
    ): Float {
        val fraction = ((value - range.min) / (range.max - range.min)).coerceIn(0.0, 1.0)
        return (panel.bottom - fraction * panel.height).toFloat()
    }

    private fun nextPanel(
        previous: ChartPanel,
        plotHeight: Float,
    ): ChartPanel {
        val captionY = previous.bottom + gapPx
        return ChartPanel(captionY, captionY + captionPx, captionY + captionPx + plotHeight)
    }
}

/** A value scale: the data's range padded to tens for heart rate, 0 to 1 for the probability. */
internal data class ValueRange(
    val min: Double,
    val max: Double,
)

/** The heart-rate scale: the range of [points] padded to tens; 50 to 120 without data. */
internal fun heartRateRange(points: List<ChartPoint>): ValueRange {
    val values = points.mapNotNull { it.hrBpm }
    if (values.isEmpty()) return ValueRange(DEFAULT_HR_MIN, DEFAULT_HR_MAX)
    val low = floor(values.min() / HR_PAD) * HR_PAD
    val high = ceil(values.max() / HR_PAD) * HR_PAD
    return ValueRange(low, if (high - low < HR_PAD) low + HR_PAD else high)
}

/** One point of a line: [tMs] is where it is drawn; `null` [value] breaks the line. */
internal data class Sample(
    val tMs: Long,
    val value: Double?,
)

/** A line's samples with the time between two neighbours that makes them connected ([stepMs]). */
internal data class Series(
    val samples: List<Sample>,
    val stepMs: Long,
)

/** One motion bar over `[startMs, endMs)`. */
internal data class Bar(
    val startMs: Long,
    val endMs: Long,
    val value: Double,
)

/**
 * The series of the visible range: the full day in five-minute buckets, the zoom window step by step. Buckets are drawn
 * at
 * their centre; a line connects only neighbours that both have a value and are one step apart.
 */
internal class ChartSeries(
    data: DayChartData,
    mode: ChartMode,
    visible: TimeSpan,
) {
    private val inView: List<ChartPoint> = data.points.filter { it.tMs >= visible.startMs && it.tMs < visible.endMs }
    private val buckets: List<ChartBucket> =
        if (mode ==
            ChartMode.FULL_DAY
        ) {
            bucketize(data.points, data.startMs, data.endMs, FULL_DAY_BUCKET_MS)
        } else {
            emptyList()
        }

    val heartRate: Series =
        if (mode == ChartMode.FULL_DAY) {
            Series(buckets.map { Sample(it.startMs + FULL_DAY_BUCKET_MS / 2, it.hrBpm) }, FULL_DAY_BUCKET_MS)
        } else {
            Series(inView.map { Sample(it.tMs, it.hrBpm) }, STEP_MS)
        }

    val probability: Series =
        if (mode == ChartMode.FULL_DAY) {
            Series(buckets.map { Sample(it.startMs + FULL_DAY_BUCKET_MS / 2, it.probability) }, FULL_DAY_BUCKET_MS)
        } else {
            Series(inView.map { Sample(it.tMs, it.probability) }, STEP_MS)
        }

    val motionBars: List<Bar> =
        if (mode == ChartMode.FULL_DAY) {
            buckets.mapNotNull { bucket -> bucket.motion?.let { Bar(bucket.startMs, bucket.endMs, it) } }
        } else {
            inView.mapNotNull { point -> point.motion?.let { Bar(point.tMs - STEP_MS, point.tMs, it) } }
        }

    /** The points of the visible range, for the scales. */
    val points: List<ChartPoint> get() = inView
}

private const val HR_PAD = 10.0
private const val DEFAULT_HR_MIN = 50.0
private const val DEFAULT_HR_MAX = 120.0

/** Whether [tMs] is inside the range: `startMs <= tMs < endMs`. */
internal operator fun TimeSpan.contains(tMs: Long): Boolean = tMs >= startMs && tMs < endMs

/** The visible range of the chart for [mode]: the whole day, or the two-hour window from [windowStartMs]. */
internal fun visibleRange(
    data: DayChartData,
    mode: ChartMode,
    windowStartMs: Long,
): TimeSpan =
    if (mode == ChartMode.ZOOM) {
        TimeSpan(windowStartMs, windowStartMs + ZOOM_WINDOW_MS)
    } else {
        TimeSpan(data.startMs, data.endMs)
    }
