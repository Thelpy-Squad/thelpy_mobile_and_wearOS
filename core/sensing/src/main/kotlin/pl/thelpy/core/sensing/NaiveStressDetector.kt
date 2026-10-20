package pl.thelpy.core.sensing

import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.SensorWindow
import java.time.Duration

/** Parameters of [NaiveStressDetector] (SPEC §10.3 steps 3–4). */
public data class NaiveDetectorParams(
    /** A window qualifies when `rmssd < rmssdMedian − k · rmssdMad` … */
    val k: Double = 1.5,
    /** … and `meanHr > hrMedian + m · hrMad`. */
    val m: Double = 1.5,
    /** Minimum number of consecutive qualifying windows for a candidate. */
    val minConsecutiveWindows: Int = 2,
    /** Windows whose starts are further apart than this are not consecutive (gap in the data). */
    val windowStep: Duration = SignalPipelineParams.DEFAULT_WINDOW_STEP,
    val windowLength: Duration = SignalPipelineParams.DEFAULT_WINDOW_LENGTH,
    /** Valid windows needed for a baseline. */
    val minBaselineWindows: Int = BaselineCalculator.DEFAULT_MIN_VALID_WINDOWS,
    /** MAD scale of the baseline (see [BaselineCalculator]). */
    val madScale: Double = BaselineCalculator.NORMAL_CONSISTENT_MAD_SCALE,
    /** Confidence of a candidate without an EDA rise. */
    val baseConfidence: Double = 0.6,
    /** Confidence when the median EDA of the episode rose by at least [edaRiseFraction] over the preceding window. */
    val edaRiseConfidence: Double = 0.8,
    val edaRiseFraction: Double = 0.1,
) {
    init {
        require(k >= 0.0 && m >= 0.0) { "k and m must be >= 0" }
        require(minConsecutiveWindows >= 1) { "minConsecutiveWindows must be >= 1" }
        require(baseConfidence in 0.0..1.0 && edaRiseConfidence in 0.0..1.0) { "confidence must be in 0..1" }
        require(edaRiseFraction >= 0.0) { "edaRiseFraction must be >= 0" }
    }
}

/**
 * The agent's reference detector (SPEC §10.3): a candidate is a run of at least `minConsecutiveWindows` consecutive
 * valid windows with low RMSSD **and** high heart rate relative to the baseline. An EDA rise only raises the
 * confidence. The algorithm team may replace it with their own [StressDetector].
 */
public class NaiveStressDetector(
    public val params: NaiveDetectorParams = NaiveDetectorParams(),
) : StressDetector {
    override val version: String = VERSION

    private val baselineCalculator = BaselineCalculator(params.minBaselineWindows, params.madScale, params.windowLength)

    override fun computeBaseline(history: List<SensorWindow>): Baseline? = baselineCalculator.compute(history)

    override fun detect(
        windows: List<SensorWindow>,
        baseline: Baseline,
    ): List<MomentCandidate> {
        val sorted = windows.sortedByTimestamp { it.windowStart }
        val rmssdLimit = baseline.rmssdMedian - params.k * baseline.rmssdMad
        val hrLimit = baseline.hrMedian + params.m * baseline.hrMad
        val result = ArrayList<MomentCandidate>()
        var runStart = -1
        for (i in sorted.indices) {
            val window = sorted[i]
            val qualifies = window.qualifies(rmssdLimit, hrLimit)
            val continuesRun = runStart >= 0 && qualifies && isConsecutive(sorted[i - 1], window)
            if (runStart >= 0 && !continuesRun) {
                addCandidate(sorted, runStart, i, result)
                runStart = -1
            }
            if (qualifies && runStart < 0) runStart = i
        }
        if (runStart >= 0) addCandidate(sorted, runStart, sorted.size, result)
        return result
    }

    private fun SensorWindow.qualifies(
        rmssdLimit: Double,
        hrLimit: Double,
    ): Boolean {
        val rmssd = rmssd
        val meanHr = meanHr
        return valid && rmssd != null && meanHr != null && rmssd < rmssdLimit && meanHr > hrLimit
    }

    private fun isConsecutive(
        previous: SensorWindow,
        next: SensorWindow,
    ): Boolean = Duration.between(previous.windowStart, next.windowStart) <= params.windowStep

    /** Adds a candidate for the run `sorted[from until to]` if it is long enough. */
    private fun addCandidate(
        sorted: List<SensorWindow>,
        from: Int,
        to: Int,
        result: MutableList<MomentCandidate>,
    ) {
        if (to - from < params.minConsecutiveWindows) return
        result +=
            MomentCandidate(
                startedAt = sorted[from].windowStart,
                endedAt = sorted[to - 1].windowStart.plus(params.windowLength),
                confidence = if (edaRose(sorted, from, to)) params.edaRiseConfidence else params.baseConfidence,
                detectorVersion = version,
            )
    }

    /** Median EDA of the run vs. the EDA of the window right before it (if any). */
    private fun edaRose(
        sorted: List<SensorWindow>,
        from: Int,
        to: Int,
    ): Boolean {
        val before = if (from > 0) sorted[from - 1].edaLevel else null
        val run = DoubleArray(to - from)
        var count = 0
        for (i in from until to) {
            val eda = sorted[i].edaLevel
            if (eda != null) run[count++] = eda
        }
        return before != null && count > 0 && Stats.medianInPlace(run, count) >= before * (1.0 + params.edaRiseFraction)
    }

    public companion object {
        public const val VERSION: String = "naive-1"
    }
}
