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
 * Each window is scored like the detector reads it (SPEC §10.3): how far RMSSD is below and mean HR above the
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
     * The series for a moment at [startedAt], or `null` without a [baseline] or with too little watch data. A minute
     * with valid windows uses only those; a minute with only windows the pipeline rejected (wrist movement, noisy
     * beats) still gets a value from them, marked [MomentTension.muted] (D-086). Minutes without any window take the
     * nearest earlier value (or the first later one), with its mark.
     */
    fun build(
        windows: List<SensorWindow>,
        baseline: Baseline?,
        startedAt: Instant,
    ): MomentTension? {
        if (baseline == null) return null
        val start = from(startedAt)
        val reliable = Buckets()
        val rejected = Buckets()
        windows.forEach { window ->
            val score = score(window, baseline) ?: return@forEach
            val offset = Duration.between(start, window.windowStart)
            if (offset.isNegative) return@forEach
            val index = (offset.toMillis() / BUCKET.toMillis()).toInt()
            if (index < BUCKETS) (if (window.valid) reliable else rejected).add(index, score)
        }
        val values: List<Pair<Float, Boolean>?> =
            List(BUCKETS) { index ->
                reliable.mean(index)?.let { tension(it) to false } ?: rejected.mean(index)?.let { tension(it) to true }
            }
        return if (values.count { it != null } < MIN_FILLED_BUCKETS) {
            null
        } else {
            val filled = fillGaps(values)
            MomentTension(values = filled.map { it.first }, muted = filled.map { it.second })
        }
    }

    /** Sum and count of scores per minute. */
    private class Buckets {
        private val sums = DoubleArray(BUCKETS)
        private val counts = IntArray(BUCKETS)

        fun add(
            index: Int,
            score: Double,
        ) {
            sums[index] += score
            counts[index]++
        }

        fun mean(index: Int): Double? = if (counts[index] > 0) sums[index] / counts[index] else null
    }

    private fun score(
        window: SensorWindow,
        baseline: Baseline,
    ): Double? {
        val rmssd = window.rmssd
        val meanHr = window.meanHr
        if (rmssd == null || meanHr == null) return null
        val rmssdScore = (baseline.rmssdMedian - rmssd) / baseline.rmssdMad.coerceAtLeast(MIN_SPREAD)
        val hrScore = (meanHr - baseline.hrMedian) / baseline.hrMad.coerceAtLeast(MIN_SPREAD)
        return (rmssdScore + hrScore) / 2
    }

    private fun tension(score: Double): Float =
        ((score - CALM_SCORE) / (HIGH_SCORE - CALM_SCORE)).coerceIn(0.0, 1.0).toFloat()

    private fun <T : Any> fillGaps(values: List<T?>): List<T> {
        val first = values.firstNotNullOf { it }
        var last = first
        return values.map { value ->
            if (value != null) last = value
            value ?: last
        }
    }
}

/**
 * The `TensionChart` data of one moment: [values] in `0..1`, one per minute; [muted] marks minutes that only had
 * windows the pipeline rejected (movement, noisy beats), drawn greyed out as less certain (D-086).
 */
internal data class MomentTension(
    val values: List<Float>,
    val muted: List<Boolean>,
) {
    val anyMuted: Boolean get() = muted.any { it }
}
