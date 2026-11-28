package pl.thelpy.wear.arousal.engine

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * numpy reductions with the same rounding as the Python reference: pairwise summation (np.sum, np.mean, np.std) and
 * the linear percentile (np.percentile, np.median). Pure: no Android types, no I/O.
 */

/** numpy reductions bit for bit: the summation order sets the last digits, so a plain loop would drift. */
@Suppress("TooManyFunctions") // One function per reference reduction, plus the helpers of their sums.
internal object NpMath {
    /** Accumulators of the blocked pairwise sum. */
    private const val LANES = 8

    /** Below this length numpy adds in order. */
    private const val LEAF_MIN = 8

    /** Up to this length the blocked loop runs; longer arrays split in halves. */
    private const val LEAF_MAX = 128

    private const val PERCENT = 100.0

    private const val HALF = 0.5

    /** Sum of a[from until to], pairwise like np.sum (the 0.0 start keeps the reference's sign of zero). */
    fun sum(
        a: DoubleArray,
        from: Int = 0,
        to: Int = a.size,
    ): Double = 0.0 + pairwise(a, from, to - from)

    /** Mean like np.mean; NaN for an empty array. */
    fun mean(a: DoubleArray): Double = if (a.isEmpty()) Double.NaN else sum(a) / a.size

    /** Standard deviation like sensor_features._std; NaN when the size is not above ddof. */
    fun std(
        a: DoubleArray,
        ddof: Int = 0,
    ): Double {
        if (a.size <= ddof) return Double.NaN
        val m = mean(a)
        val squares = DoubleArray(a.size) { (a[it] - m) * (a[it] - m) }
        return sqrt(sum(squares) / (a.size - ddof))
    }

    /** Linear percentile like np.percentile, q in [0, 100]; copies and sorts; NaN for an empty array. */
    fun percentile(
        a: DoubleArray,
        q: Double,
    ): Double = percentileOfSorted(sortedCopy(a), q)

    /** The linear percentile of an array already in ascending order (see [percentile]). */
    fun percentileOfSorted(
        sorted: DoubleArray,
        q: Double,
    ): Double {
        if (sorted.isEmpty()) return Double.NaN
        val virtualIndex = (sorted.size - 1) * (q / PERCENT)
        val lo = floor(virtualIndex).toInt()
        val hi = min(lo + 1, sorted.size - 1)
        val g = virtualIndex - lo
        val diff = sorted[hi] - sorted[lo]
        return if (g < HALF) sorted[lo] + diff * g else sorted[hi] - diff * (1 - g)
    }

    /** Median like np.median (the mean of the two middle values when the size is even); NaN for an empty array. */
    fun median(a: DoubleArray): Double {
        if (a.isEmpty()) return Double.NaN
        val sorted = sortedCopy(a)
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (0.0 + sorted[mid - 1] + sorted[mid]) / 2
    }

    /** The nearest-rank percentile of app_rule.percentile_nearest_rank; NaN for an empty array. */
    fun nearestRank(
        a: DoubleArray,
        p: Double,
    ): Double {
        if (a.isEmpty()) return Double.NaN
        val sorted = sortedCopy(a)
        val rank = min(max(ceil(p * sorted.size).toInt(), 1), sorted.size)
        return sorted[rank - 1]
    }

    /** The values that are finite, in their order. */
    fun finite(a: DoubleArray): DoubleArray {
        val kept = DoubleArray(a.size)
        var count = 0
        for (v in a) {
            if (v.isFinite()) {
                kept[count] = v
                count++
            }
        }
        return kept.copyOf(count)
    }

    private fun sortedCopy(a: DoubleArray): DoubleArray = a.copyOf().also { it.sort() }

    private fun pairwise(
        a: DoubleArray,
        start: Int,
        n: Int,
    ): Double =
        when {
            n < LEAF_MIN -> {
                sequential(a, start, n)
            }

            n <= LEAF_MAX -> {
                blocked(a, start, n)
            }

            else -> {
                val half = n / 2
                val n2 = half - half % LANES
                pairwise(a, start, n2) + pairwise(a, start + n2, n - n2)
            }
        }

    private fun sequential(
        a: DoubleArray,
        start: Int,
        n: Int,
    ): Double {
        var r = 0.0
        for (i in start until start + n) r += a[i]
        return r
    }

    /** numpy's blocked loop: 8 running sums, combined as a balanced tree, then the tail in order. */
    private fun blocked(
        a: DoubleArray,
        start: Int,
        n: Int,
    ): Double {
        val r = DoubleArray(LANES) { a[start + it] }
        val limit = n - n % LANES
        var i = LANES
        while (i < limit) {
            for (j in 0 until LANES) r[j] += a[start + i + j]
            i += LANES
        }
        var width = LANES
        while (width > 1) {
            val half = width / 2
            for (k in 0 until half) r[k] = r[2 * k] + r[2 * k + 1]
            width = half
        }
        var res = r[0]
        for (t in limit until n) res += a[start + t]
        return res
    }
}
