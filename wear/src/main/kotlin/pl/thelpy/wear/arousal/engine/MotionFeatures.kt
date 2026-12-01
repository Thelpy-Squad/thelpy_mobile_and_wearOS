package pl.thelpy.wear.arousal.engine

import kotlin.math.sqrt

/*
 * Wrist motion of one window, as sensor_features.motion_features computes it causally: the linear acceleration
 * magnitude on a 50 Hz grid with gravity removed, the share of active seconds, the gyroscope magnitude and the wrist
 * orientation, for the pre and early segments. Pure: no Android types, no I/O.
 */

/** The motion features of a step's window: 16 keys, NaN where the sensor is missing or too short. */
internal object MotionFeatures {
    /** The grid of the linear acceleration, 50 Hz (ACC_GRID_HZ). */
    private const val GRID_STEP_S = 0.02

    /** A one-second epoch is active when the std of its linear magnitude is above this (ACTIVE_STD_MS2). */
    private const val ACTIVE_STD = 0.1

    /** A run of finite grid points gets its gravity removed only when it has more points than this. */
    private const val MIN_GRAVITY_RUN = 9

    /** The axes of an accelerometer row. */
    private const val AXES = 3

    private const val P90 = 90.0

    fun compute(
        buffer: RawBuffer,
        tMs: Long,
    ): Map<String, Double> {
        val tNs = tMs * NS_PER_MS
        val from = tMs - RawBuffer.WINDOW_MS
        val out = LinkedHashMap<String, Double>()
        putLinearAcceleration(out, SensorRows.of(buffer.rows(RawStream.ACC, from, tMs)), tNs)
        putGyro(out, SensorRows.of(buffer.rows(RawStream.GYR, from, tMs)), tNs)
        putWristZ(out, SensorRows.of(buffer.rows(RawStream.GRAV, from, tMs)), tNs)
        return out
    }

    /** The linear magnitude's mean, std and p90, and the active-second share. */
    private fun putLinearAcceleration(
        out: MutableMap<String, Double>,
        acc: SensorRows,
        tNs: Long,
    ) {
        val grid = GridResample.resample(acc.tsNs, acc.columns, GRID_STEP_S)
        val removed = removeGravity(grid.columns)
        val magnitudes = DoubleArray(removed[0].size) { i -> magnitude(removed[0][i], removed[1][i], removed[2][i]) }
        val linear = finitePoints(grid.gridNs, magnitudes)
        putSegmentStats(out, "motion_linmag", linear, tNs, withP90 = true)
        putActiveFraction(out, linear, tNs)
    }

    /** Per run of finite grid points longer than [MIN_GRAVITY_RUN]: the values minus their causal low-pass. */
    private fun removeGravity(xyz: Array<DoubleArray>): Array<DoubleArray> {
        val rows = xyz[0].size
        val out = Array(AXES) { DoubleArray(rows) { Double.NaN } }
        val finite = BooleanArray(rows) { r -> xyz.all { it[r].isFinite() } }
        for (run in GridResample.runs(finite)) {
            if (run.last - run.first + 1 <= MIN_GRAVITY_RUN) continue
            val low = Array(AXES) { SosFilter.GRAVITY_LOWPASS.causal(xyz[it], run.first, run.last + 1) }
            for (c in 0 until AXES) {
                for (r in run) out[c][r] = xyz[c][r] - low[c][r - run.first]
            }
        }
        return out
    }

    /** Gyroscope magnitude (rad/s scaled to deg/s first), mean and std over each segment. */
    private fun putGyro(
        out: MutableMap<String, Double>,
        gyro: SensorRows,
        tNs: Long,
    ) {
        val scale = WindowFeatures.GYRO_DEG_PER_RAD
        val values =
            DoubleArray(gyro.size) { i ->
                magnitude(gyro.columns[0][i] * scale, gyro.columns[1][i] * scale, gyro.columns[2][i] * scale)
            }
        putSegmentStats(out, "motion_gyro", TimedValues(gyro.tsNs, values), tNs, withP90 = false)
    }

    /** The gravity's z over its norm (the wrist's orientation), mean and std over each segment. */
    private fun putWristZ(
        out: MutableMap<String, Double>,
        grav: SensorRows,
        tNs: Long,
    ) {
        val values =
            DoubleArray(grav.size) { i ->
                val norm = magnitude(grav.columns[0][i], grav.columns[1][i], grav.columns[2][i])
                if (norm > 0.0) grav.columns[2][i] / norm else Double.NaN
            }
        putSegmentStats(out, "motion_wrist_z", TimedValues(grav.tsNs, values), tNs, withP90 = false)
    }

    /** sqrt((x * x + y * y) + z * z), the order of numpy's norm over three values. */
    private fun magnitude(
        x: Double,
        y: Double,
        z: Double,
    ): Double = sqrt(x * x + y * y + z * z)

    /** The values with finite entries only, stamps kept in step. */
    private fun finitePoints(
        tsNs: LongArray,
        values: DoubleArray,
    ): TimedValues {
        val keep = values.indices.filter { values[it].isFinite() }
        return TimedValues(LongArray(keep.size) { tsNs[keep[it]] }, DoubleArray(keep.size) { values[keep[it]] })
    }

    /** <prefix>_mean_<segment>, _std_ (ddof 0) and optionally _p90_ over the finite values of each segment. */
    private fun putSegmentStats(
        out: MutableMap<String, Double>,
        prefix: String,
        values: TimedValues,
        tNs: Long,
        withP90: Boolean,
    ) {
        for (segment in WindowSegment.entries) {
            val x = NpMath.finite(valuesIn(values, tNs, segment))
            out["${prefix}_mean_${segment.suffix}"] = NpMath.mean(x)
            out["${prefix}_std_${segment.suffix}"] = NpMath.std(x, 0)
            if (withP90) out["${prefix}_p90_${segment.suffix}"] = NpMath.percentile(x, P90)
        }
    }

    /** The share of active one-second epochs (std over the second above [ACTIVE_STD]) in each segment. */
    private fun putActiveFraction(
        out: MutableMap<String, Double>,
        linear: TimedValues,
        tNs: Long,
    ) {
        val epochs = GroupStats.secondVariances(linear.tsNs, linear.values, ddof = 1)
        val active = BooleanArray(epochs.variance.size) { sqrt(epochs.variance[it]) > ACTIVE_STD }
        for (segment in WindowSegment.entries) {
            val inSegment =
                epochs.secondsNs.indices.filter {
                    segment.contains(WindowSegment.relativeSeconds(epochs.secondsNs[it], tNs))
                }
            out["motion_active_frac_${segment.suffix}"] =
                if (inSegment.isEmpty()) Double.NaN else inSegment.count { active[it] }.toDouble() / inSegment.size
        }
    }

    /** The values whose stamps lie in [segment]. */
    private fun valuesIn(
        values: TimedValues,
        tNs: Long,
        segment: WindowSegment,
    ): DoubleArray {
        val keep =
            values.values.indices.filter {
                segment.contains(WindowSegment.relativeSeconds(values.tsNs[it], tNs))
            }
        return DoubleArray(keep.size) { values.values[keep[it]] }
    }

    /** Values on stamps (ns), in stamp order. */
    private class TimedValues(
        val tsNs: LongArray,
        val values: DoubleArray,
    )
}
