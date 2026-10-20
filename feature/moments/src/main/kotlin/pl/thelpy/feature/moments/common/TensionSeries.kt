package pl.thelpy.feature.moments.common

import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.SensorWindow
import java.time.Duration
import java.time.Instant

/**
 * Relative body tension around a moment for the `TensionChart` (SPEC §4 C11): one value in `0..1` per minute from
 * −15 to +15 min, the moment at [MARKER_INDEX]. No numbers reach the UI (no HR/HRV values), only tension relative to
 * the patient's own baseline.
 *
 * Each valid window is scored like the detector reads it (SPEC §10.3): how far RMSSD is below and mean HR above the
 * baseline median, in baseline MADs (already scaled, D-019), averaged. A score of [CALM_SCORE] or less is 0 (calm),
 * [HIGH_SCORE] or more is 1, so the detection threshold (1.5) lands in the upper third of the scale.
 */
internal object TensionSeries {
    val HALF_SPAN: Duration = Duration.ofMinutes(15)
    private val BUCKET: Duration = Duration.ofMinutes(1)
    const val BUCKETS: Int = 30
    const val MARKER_INDEX: Int = BUCKETS / 2

    /** At least this many minutes need data; otherwise the chart would mostly show invented values. */
    const val MIN_FILLED_BUCKETS: Int = 10

    private const val CALM_SCORE = -1.0
    private const val HIGH_SCORE = 2.5
    private const val MIN_SPREAD = 1e-6

    /** Start of the chart range for a moment starting at [startedAt]. */
    fun from(startedAt: Instant): Instant = startedAt.minus(HALF_SPAN)

    /** End (exclusive) of the chart range. */
    fun to(startedAt: Instant): Instant = startedAt.plus(HALF_SPAN)

    /**
     * The series for a moment at [startedAt], or `null` without a [baseline] or with too little watch data. Minutes
     * without a valid window take the nearest earlier value (or the first later one).
     */
    fun build(
        windows: List<SensorWindow>,
        baseline: Baseline?,
        startedAt: Instant,
    ): List<Float>? {
        if (baseline == null) return null
        val start = from(startedAt)
        val sums = DoubleArray(BUCKETS)
        val counts = IntArray(BUCKETS)
        windows.forEach { window ->
            val score = score(window, baseline) ?: return@forEach
            val offset = Duration.between(start, window.windowStart)
            if (offset.isNegative) return@forEach
            val index = (offset.toMillis() / BUCKET.toMillis()).toInt()
            if (index < BUCKETS) {
                sums[index] += score
                counts[index]++
            }
        }
        val values: List<Float?> =
            List(BUCKETS) { index -> if (counts[index] > 0) tension(sums[index] / counts[index]) else null }
        return if (values.count { it != null } < MIN_FILLED_BUCKETS) null else fillGaps(values)
    }

    private fun score(
        window: SensorWindow,
        baseline: Baseline,
    ): Double? {
        val rmssd = window.rmssd
        val meanHr = window.meanHr
        if (!window.valid || rmssd == null || meanHr == null) return null
        val rmssdScore = (baseline.rmssdMedian - rmssd) / baseline.rmssdMad.coerceAtLeast(MIN_SPREAD)
        val hrScore = (meanHr - baseline.hrMedian) / baseline.hrMad.coerceAtLeast(MIN_SPREAD)
        return (rmssdScore + hrScore) / 2
    }

    private fun tension(score: Double): Float =
        ((score - CALM_SCORE) / (HIGH_SCORE - CALM_SCORE)).coerceIn(0.0, 1.0).toFloat()

    private fun fillGaps(values: List<Float?>): List<Float> {
        val first = values.firstNotNullOf { it }
        var last = first
        return values.map { value ->
            if (value != null) last = value
            value ?: last
        }
    }
}
