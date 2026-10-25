package pl.thelpy.core.sensing

import kotlin.math.abs
import kotlin.math.ceil

/** Small deterministic statistics helpers working on primitive arrays. */
internal object Stats {
    /**
     * Median of `values[0 until count]` (average of the two middle values for an even count). Sorts that prefix of
     * [values] in place. Returns `NaN` for `count == 0`.
     */
    fun medianInPlace(
        values: DoubleArray,
        count: Int = values.size,
    ): Double {
        if (count == 0) return Double.NaN
        values.sort(fromIndex = 0, toIndex = count)
        val mid = count / 2
        return if (count % 2 == 1) values[mid] else (values[mid - 1] + values[mid]) / 2.0
    }

    /**
     * Nearest-rank [percentile] (`0 < percentile ≤ 1`) of `values[0 until count]`: the smallest value with at least
     * that share of the values at or below it. Sorts that prefix of [values] in place. Returns `NaN` for `count == 0`.
     */
    fun percentileInPlace(
        values: DoubleArray,
        percentile: Double,
        count: Int = values.size,
    ): Double {
        if (count == 0) return Double.NaN
        values.sort(fromIndex = 0, toIndex = count)
        val rank = ceil(percentile * count).toInt().coerceIn(1, count)
        return values[rank - 1]
    }

    /** Median and (unscaled) median absolute deviation of [values]; the array is reordered. */
    fun medianAndMad(values: DoubleArray): Pair<Double, Double> {
        val median = medianInPlace(values)
        for (i in values.indices) values[i] = abs(values[i] - median)
        return median to medianInPlace(values)
    }
}
