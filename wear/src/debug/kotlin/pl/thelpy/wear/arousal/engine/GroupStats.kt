package pl.thelpy.wear.arousal.engine

/*
 * Per floor-second Welford variances, as pandas groupby(floor('s')).var/std computes them: the sensor-feature
 * segments and the active-second fraction are built from these.
 */

/** Per floor-second group of a non-decreasing ns time axis: the group start (ns) and the variance. */
internal class SecondGroups(
    val secondsNs: LongArray,
    val variance: DoubleArray,
)

/** pandas groupby(floor('s')).var(ddof) on a sorted ns axis, with Welford's update so the rounding matches. */
internal object GroupStats {
    private const val NS_PER_SECOND = 1_000_000_000L

    /**
     * Groups consecutive entries by floorDiv(tsNs, 1e9) * 1e9 (tsNs must be non-decreasing), Welford variance with
     * [ddof], NaN values skipped. A group whose count - ddof <= 0 is NaN; [dropNaN] leaves those groups out.
     */
    fun secondVariances(
        tsNs: LongArray,
        values: DoubleArray,
        ddof: Int,
        dropNaN: Boolean = true,
    ): SecondGroups {
        val seconds = LongArray(tsNs.size)
        val variances = DoubleArray(tsNs.size)
        var groups = 0
        var start = 0
        while (start < tsNs.size) {
            val second = secondOf(tsNs[start])
            val end = groupEnd(tsNs, start, second)
            val variance = welfordVariance(values, start, end, ddof)
            if (!dropNaN || !variance.isNaN()) {
                seconds[groups] = second
                variances[groups] = variance
                groups++
            }
            start = end
        }
        return SecondGroups(seconds.copyOf(groups), variances.copyOf(groups))
    }

    private fun secondOf(ns: Long): Long = Math.floorDiv(ns, NS_PER_SECOND) * NS_PER_SECOND

    private fun groupEnd(
        tsNs: LongArray,
        start: Int,
        second: Long,
    ): Int {
        var end = start
        while (end < tsNs.size && secondOf(tsNs[end]) == second) end++
        return end
    }

    /** Variance of the non-NaN values in [start, end) with ddof, NaN when the count minus ddof is not positive. */
    private fun welfordVariance(
        values: DoubleArray,
        start: Int,
        end: Int,
        ddof: Int,
    ): Double {
        var count = 0
        var mean = 0.0
        var ssq = 0.0
        for (i in start until end) {
            val v = values[i]
            if (v.isNaN()) continue
            count++
            val old = mean
            mean += (v - old) / count
            ssq += (v - mean) * (v - old)
        }
        return if (count - ddof <= 0) Double.NaN else ssq / (count - ddof)
    }
}
