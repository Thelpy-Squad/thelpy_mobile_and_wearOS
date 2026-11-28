package pl.thelpy.wear.arousal.engine

import kotlin.math.sqrt

/*
 * The app's motion value of a step (replay/stream._raw_motion): the nearest-rank 90th percentile of the per-second
 * population variance of the acceleration magnitude over the 60 s before the step. Pure: no Android types, no I/O.
 */

/** The motion metric of a step; the acc_s stream is used when it has a second in the window, else acc. */
internal object MotionMetric {
    /** The window of the metric: [t - 60 s, t). */
    const val WINDOW_MS: Long = 60_000L

    /** The nearest-rank percentile of the per-second variances (motion_percentile). */
    const val PERCENTILE: Double = 0.9

    /** The metric at [tMs]; NaN when neither stream has a second in the window. */
    fun compute(
        buffer: RawBuffer,
        tMs: Long,
    ): Double {
        val fromMs = tMs - WINDOW_MS
        val accS = secondVariances(buffer.rows(RawStream.ACC_S, fromMs, tMs))
        val seconds = if (accS.isNotEmpty()) accS else secondVariances(buffer.rows(RawStream.ACC, fromMs, tMs))
        return NpMath.nearestRank(seconds, PERCENTILE)
    }

    /** The population variance (ddof 0) of the magnitude within each clock second, in second order. */
    private fun secondVariances(table: SampleTable): DoubleArray {
        val magnitude =
            DoubleArray(table.size) { i ->
                val x = table.columns[0][i]
                val y = table.columns[1][i]
                val z = table.columns[2][i]
                sqrt(x * x + y * y + z * z)
            }
        val tsNs = LongArray(table.size) { table.tsMs[it] * NS_PER_MS }
        return GroupStats.secondVariances(tsNs, magnitude, ddof = 0).variance
    }
}
