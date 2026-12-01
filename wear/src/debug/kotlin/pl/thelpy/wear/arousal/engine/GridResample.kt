package pl.thelpy.wear.arousal.engine

/*
 * The uniform grid and the linear resampling of sensor_features._resample, and the runs of a mask (_runs). Pure:
 * no Android types, no I/O. Grid times are i * step as doubles, so the interpolation weights match numpy's.
 */

/** Samples on a grid: [gridNs] is the grid stamp (ns), [columns] the values, columns[c][i] at gridNs[i]. */
internal class Resampled(
    val gridNs: LongArray,
    val columns: Array<DoubleArray>,
)

/** The grid of sensor_features._resample: offsets from the first sample, and the linear interpolation onto it. */
internal object GridResample {
    /** Grid points between two samples further apart than this stay NaN. */
    internal const val MAX_GAP_S: Double = 0.5

    private const val NS_PER_SECOND = 1_000_000_000L

    /** Tolerance on the grid's end, as in np.arange(0.0, tLast + 1e-9, step). */
    private const val END_EPSILON_S = 1e-9

    /** Scale of the fraction of a second, the way pandas converts float seconds to timedeltas. */
    private const val DECIMAL_SCALE = 1e9

    /** pandas to_timedelta(np.arange(0.0, tLast + 1e-9, step), 's') as ns offsets from the first sample. */
    fun gridOffsetsNs(
        tLastS: Double,
        stepS: Double,
    ): LongArray {
        val seconds = gridSeconds(tLastS, stepS)
        return LongArray(seconds.size) { secondsToNs(seconds[it]) }
    }

    /**
     * sensor_features._resample on tsNs (strictly increasing, columns[c][row]). Linear interpolation between
     * neighbours whose rows are all finite; a grid point is NaN when its neighbours are more than [maxGapS] apart or
     * it lies outside the samples. Empty input gives an empty result.
     */
    fun resample(
        tsNs: LongArray,
        columns: Array<DoubleArray>,
        stepS: Double,
        maxGapS: Double = MAX_GAP_S,
    ): Resampled {
        if (tsNs.isEmpty()) return Resampled(LongArray(0), Array(columns.size) { DoubleArray(0) })
        val origin = tsNs[0]
        val t = DoubleArray(tsNs.size) { (tsNs[it] - origin).toDouble() / NS_PER_SECOND }
        val gridT = gridSeconds(t[t.size - 1], stepS)
        val gridNs = LongArray(gridT.size) { origin + secondsToNs(gridT[it]) }
        val samples = finiteRows(columns, tsNs.size)
        val out =
            if (samples.size < 2) {
                Array(columns.size) { DoubleArray(gridT.size) { Double.NaN } }
            } else {
                val st = DoubleArray(samples.size) { t[samples[it]] }
                val values = Array(columns.size) { c -> DoubleArray(samples.size) { columns[c][samples[it]] } }
                interpolate(st, values, gridT, maxGapS)
            }
        return Resampled(gridNs, out)
    }

    /** Maximal runs of true in [mask], as index ranges (start..endInclusive). */
    fun runs(mask: BooleanArray): List<IntRange> {
        val found = ArrayList<IntRange>()
        var start = -1
        for (i in mask.indices) {
            if (mask[i] && start < 0) {
                start = i
            } else if (!mask[i] && start >= 0) {
                found.add(start until i)
                start = -1
            }
        }
        if (start >= 0) found.add(start until mask.size)
        return found
    }

    /** np.arange(0.0, tLast + 1e-9, step) as doubles: element i is i * step. */
    private fun gridSeconds(
        tLastS: Double,
        stepS: Double,
    ): DoubleArray {
        val stop = tLastS + END_EPSILON_S
        val count = if (stop <= 0.0) 0 else Math.ceil(stop / stepS).toInt()
        return DoubleArray(count) { it * stepS }
    }

    /** pandas' float-seconds to ns: truncated whole seconds, then the fraction rounded to nanoseconds. */
    private fun secondsToNs(seconds: Double): Long {
        val base = seconds.toLong()
        val frac = Math.rint((seconds - base) * DECIMAL_SCALE) / DECIMAL_SCALE
        return base * NS_PER_SECOND + (frac * DECIMAL_SCALE).toLong()
    }

    /** The row indices whose values in every column are finite, in order. */
    private fun finiteRows(
        columns: Array<DoubleArray>,
        rows: Int,
    ): IntArray {
        val kept = IntArray(rows)
        var count = 0
        for (row in 0 until rows) {
            if (columns.all { it[row].isFinite() }) {
                kept[count] = row
                count++
            }
        }
        return kept.copyOf(count)
    }

    /** Linear interpolation of [values] (rows at stamps [st], ascending) onto [gridT]; NaN outside or across gaps. */
    private fun interpolate(
        st: DoubleArray,
        values: Array<DoubleArray>,
        gridT: DoubleArray,
        maxGapS: Double,
    ): Array<DoubleArray> {
        val out = Array(values.size) { DoubleArray(gridT.size) { Double.NaN } }
        var right = 0
        for (i in gridT.indices) {
            val g = gridT[i]
            while (right < st.size && st[right] < g) right++
            val r = minOf(maxOf(right, 1), st.size - 1)
            val l = r - 1
            val span = st[r] - st[l]
            val usable = g >= st[0] - END_EPSILON_S && g <= st[st.size - 1] + END_EPSILON_S && span <= maxGapS
            if (!usable) continue
            val w = (g - st[l]) / span
            for (c in values.indices) {
                out[c][i] = values[c][l] + w * (values[c][r] - values[c][l])
            }
        }
        return out
    }
}
