package pl.thelpy.wear.arousal.engine

/*
 * The 39 base features of one step's window, as sensor_features.window_features (causal) computes them on the rows
 * replay/raw_features hands it. The groups live in MotionFeatures, PpgFeatures and ScalarFeatures; this file holds the
 * coverage group, the segments and the sorted rows they share. Pure: no Android types, no I/O.
 */

/** The segments of a window, in seconds relative to the step (sensor_features' PRE_S, EARLY_LO_S and EARLY_HI_S). */
internal enum class WindowSegment(
    val suffix: String,
) {
    PRE("pre"),
    EARLY("early"),
    ;

    /** Whether a stamp [relS] seconds from the step lies in this segment. */
    fun contains(relS: Double): Boolean =
        when (this) {
            PRE -> relS >= -PRE_S && relS < 0.0
            EARLY -> relS >= -PRE_S && relS < EARLY_END_S
        }

    companion object {
        /** The pre segment reaches back this many seconds from the step. */
        private const val PRE_S: Double = 150.0

        /** The early segment ends this many seconds before the step. */
        private const val EARLY_END_S: Double = -90.0

        /** Seconds from [tNs] to [stampNs], as the reference's (stamp - t) / 1e9. */
        fun relativeSeconds(
            stampNs: Long,
            tNs: Long,
        ): Double = (stampNs - tNs).toDouble() / NS_PER_SECOND

        /** Seconds the coverage features count against: the pre segment's length. */
        const val PRE_LENGTH_S: Double = 150.0
    }
}

/**
 * The rows of one sensor in a window as sensor_features._sorted gives them: ns stamps, and the first row of each ts
 * kept (the rows arrive stable-sorted, so the first is the earliest arrival).
 */
internal class SensorRows(
    val tsNs: LongArray,
    val columns: Array<DoubleArray>,
) {
    val size: Int get() = tsNs.size

    companion object {
        /** The rows of [table] with one row per ts (the first), stamps in ns. */
        fun of(table: SampleTable): SensorRows {
            val keep = (0 until table.size).filter { it == 0 || table.tsMs[it] != table.tsMs[it - 1] }
            return SensorRows(
                tsNs = LongArray(keep.size) { table.tsMs[keep[it]] * NS_PER_MS },
                columns = Array(table.columns.size) { c -> DoubleArray(keep.size) { table.columns[c][keep[it]] } },
            )
        }
    }
}

/** The 39 base features of a step's window, keyed by FeatureNames.ALL; NaN marks a missing feature. */
internal object WindowFeatures {
    /** The training gyroscope is deg/s and the watch gives rad/s: the rows are scaled by this before the magnitude. */
    const val GYRO_DEG_PER_RAD: Double = 57.2958

    private const val ACC_RATE_HZ = 50.0
    private const val GYR_RATE_HZ = 50.0
    private const val GRAV_RATE_HZ = 50.0
    private const val PPG_RATE_HZ = 25.0
    private const val PRESSURE_RATE_HZ = 1.0
    private const val LIGHT_RATE_HZ = 1.0

    /** The 39 base features of the window [tMs - 150 s, tMs) (keys = FeatureNames.ALL, NaN = missing). */
    fun compute(
        buffer: RawBuffer,
        tMs: Long,
    ): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        out.putAll(MotionFeatures.compute(buffer, tMs))
        out.putAll(PpgFeatures.compute(buffer, tMs))
        out.putAll(ScalarFeatures.compute(buffer, tMs))
        putCoverage(out, buffer, tMs)
        return out
    }

    /** cov_<S>_pre and gapmax_<S>_pre_s over every window row (exact duplicates dropped), as the reference counts. */
    private fun putCoverage(
        out: MutableMap<String, Double>,
        buffer: RawBuffer,
        tMs: Long,
    ) {
        val from = tMs - RawBuffer.WINDOW_MS
        putCoverage(out, "ACC", nanos(buffer.rows(RawStream.ACC, from, tMs)), ACC_RATE_HZ)
        putCoverage(out, "GYR", nanos(buffer.rows(RawStream.GYR, from, tMs)), GYR_RATE_HZ)
        putCoverage(out, "GRAV", nanos(buffer.rows(RawStream.GRAV, from, tMs)), GRAV_RATE_HZ)
        putCoverage(out, "HRM_RAW", nanos(buffer.rows(RawStream.PPG, from, tMs)), PPG_RATE_HZ)
        putCoverage(out, "PRESSURE", nanos(buffer.rows(RawStream.PRS, from, tMs)), PRESSURE_RATE_HZ)
        putCoverage(out, "LIGHT", LightTable.labels(buffer, tMs).labelsNs(), LIGHT_RATE_HZ)
    }

    private fun putCoverage(
        out: MutableMap<String, Double>,
        sensor: String,
        tsNs: LongArray,
        rateHz: Double,
    ) {
        out["cov_${sensor}_pre"] = tsNs.size / (rateHz * WindowSegment.PRE_LENGTH_S)
        out["gapmax_${sensor}_pre_s"] = maxGapSeconds(tsNs)
    }

    /** The largest gap between consecutive (sorted) stamps in seconds; NaN below two stamps. */
    private fun maxGapSeconds(tsNs: LongArray): Double {
        if (tsNs.size < 2) return Double.NaN
        var widest = 0L
        for (i in 1 until tsNs.size) widest = maxOf(widest, tsNs[i] - tsNs[i - 1])
        return Math.floorDiv(widest, NS_PER_SECOND) + Math.floorMod(widest, NS_PER_SECOND) / NS_PER_SECOND.toDouble()
    }

    private fun nanos(table: SampleTable): LongArray = LongArray(table.size) { table.tsMs[it] * NS_PER_MS }
}
