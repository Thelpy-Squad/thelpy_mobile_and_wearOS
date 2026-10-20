package pl.thelpy.core.sensing

import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.SensorWindow
import java.time.Duration

/**
 * Baseline (SPEC §10.3 step 3): median and MAD of `rmssd` and `meanHr` over the valid windows of a history.
 *
 * MAD is the median absolute deviation multiplied by [madScale]; the default 1.4826 makes it a consistent estimate of
 * the standard deviation for normally distributed data (as R's `mad()`), so `k = 1.5` means "1.5 σ". Use `1.0` for
 * the raw MAD. Deterministic: `computedAt` is the end of the latest window in the history, not "now".
 */
public class BaselineCalculator(
    /** Fewer valid windows than this yield no baseline. */
    private val minValidWindows: Int = DEFAULT_MIN_VALID_WINDOWS,
    private val madScale: Double = NORMAL_CONSISTENT_MAD_SCALE,
    private val windowLength: Duration = SignalPipelineParams.DEFAULT_WINDOW_LENGTH,
) {
    init {
        require(minValidWindows >= 1) { "minValidWindows must be >= 1" }
        require(madScale > 0.0) { "madScale must be > 0" }
    }

    public fun compute(history: List<SensorWindow>): Baseline? {
        val valid = history.filter { it.valid && it.rmssd != null && it.meanHr != null }
        if (valid.size < minValidWindows) return null
        val (rmssdMedian, rmssdMad) = Stats.medianAndMad(DoubleArray(valid.size) { valid[it].rmssd ?: Double.NaN })
        val (hrMedian, hrMad) = Stats.medianAndMad(DoubleArray(valid.size) { valid[it].meanHr ?: Double.NaN })
        return Baseline(
            computedAt = history.maxOf { it.windowStart }.plus(windowLength),
            rmssdMedian = rmssdMedian,
            rmssdMad = rmssdMad * madScale,
            hrMedian = hrMedian,
            hrMad = hrMad * madScale,
            daysOfData = valid.mapTo(HashSet()) { it.windowStart.warsawDate() }.size,
        )
    }

    public companion object {
        /** 30 minutes of valid windows (60 s every 30 s). */
        public const val DEFAULT_MIN_VALID_WINDOWS: Int = 60

        /** `1 / Φ⁻¹(3/4)`: MAD × this estimates σ of a normal distribution. */
        public const val NORMAL_CONSISTENT_MAD_SCALE: Double = 1.4826
    }
}
