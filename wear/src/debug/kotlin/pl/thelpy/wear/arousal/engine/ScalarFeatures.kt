package pl.thelpy.wear.arousal.engine

import kotlin.math.ln1p
import kotlin.math.max

/*
 * The pressure, light and pedometer features of one window, as sensor_features computes them causally: the pressure
 * slope, the light level from the one-value-per-second table (light_one_hz), and the pedometer's step gain. Pure: no
 * Android types, no I/O.
 */

/** The light labels of a step: one label per second (label = second + 1 s), its lux value, in label order. */
internal class LightLabels(
    val labelsMs: LongArray,
    val lux: DoubleArray,
) {
    val size: Int get() = labelsMs.size

    /** The label stamps in ns, for the coverage features. */
    fun labelsNs(): LongArray = LongArray(size) { labelsMs[it] * NS_PER_MS }
}

/**
 * sensor_features' LIGHT table in the live semantics (replay/raw_features.light_one_hz): each clock second takes its
 * last non-NaN lux sample, labelled with the second's end; a label holds the latest value at or before it for at most
 * 300 s. A step sees the labels in [t - 150 s, t).
 */
internal object LightTable {
    /** A value is held for at most this many seconds (light_one_hz's ffill_s). */
    private const val FILL_S = 300

    /** Slots are the seconds of lux history: slot i is the label t - 451 s + i s, the last one t - 1 s. */
    private const val SLOTS = 451

    /** The labels a step uses: the last 150 slots. */
    private const val WINDOW_SLOTS = 150

    private const val SECOND_MS = 1_000L

    /** The labels of the window [t - 150 s, t) that hold a value. */
    fun labels(
        buffer: RawBuffer,
        tMs: Long,
    ): LightLabels {
        val baseMs = tMs - RawBuffer.LIGHT_HISTORY_MS
        val lux = buffer.rows(RawStream.LUX, baseMs, tMs)
        val lastOfSecond = DoubleArray(SLOTS) { Double.NaN }
        for (r in 0 until lux.size) {
            val value = lux.columns[0][r]
            val slot = Math.floorDiv(lux.tsMs[r] - baseMs, SECOND_MS).toInt() + 1
            if (!value.isNaN() && slot < SLOTS) lastOfSecond[slot] = value
        }
        val filled = fillForward(lastOfSecond)
        val kept = (SLOTS - WINDOW_SLOTS until SLOTS).filter { !filled[it].isNaN() }
        return LightLabels(
            labelsMs = LongArray(kept.size) { baseMs + kept[it] * SECOND_MS },
            lux = DoubleArray(kept.size) { filled[kept[it]] },
        )
    }

    /** Each slot takes the latest value at or before it, when that value is at most [FILL_S] slots earlier. */
    private fun fillForward(values: DoubleArray): DoubleArray {
        val out = DoubleArray(values.size) { Double.NaN }
        var last = -1
        for (i in values.indices) {
            if (!values[i].isNaN()) last = i
            if (last >= 0 && i - last <= FILL_S) out[i] = values[last]
        }
        return out
    }
}

/** The pressure, light and pedometer features of a step's window: 4 keys, NaN where the sensor is missing. */
internal object ScalarFeatures {
    private const val SECONDS_PER_MINUTE = 60.0

    fun compute(
        buffer: RawBuffer,
        tMs: Long,
    ): Map<String, Double> {
        val from = tMs - RawBuffer.WINDOW_MS
        val light =
            LightTable
                .labels(buffer, tMs)
                .lux
                .map { ln1p(max(it, 0.0)) }
                .toDoubleArray()
        val pressure = SensorRows.of(buffer.rows(RawStream.PRS, from, tMs))
        return mapOf(
            "pressure_v1_slope_pre" to pressureSlope(pressure, tMs * NS_PER_MS),
            "light_mean_pre" to NpMath.mean(light),
            "light_std_pre" to NpMath.std(light, 0),
            "ped_steps_gain_pre" to pedometerGain(SensorRows.of(buffer.rows(RawStream.STP, from, tMs))),
        )
    }

    /** The slope of the pressure against time, per minute, over the pre segment (the first row is the origin). */
    private fun pressureSlope(
        rows: SensorRows,
        tNs: Long,
    ): Double {
        if (rows.size == 0) return Double.NaN
        val pre =
            rows.tsNs.indices.filter {
                WindowSegment.PRE.contains(WindowSegment.relativeSeconds(rows.tsNs[it], tNs))
            }
        val seconds = DoubleArray(pre.size) { WindowSegment.relativeSeconds(rows.tsNs[pre[it]], rows.tsNs[0]) }
        val values = DoubleArray(pre.size) { rows.columns[0][pre[it]] }
        return slopePerMinute(seconds, values)
    }

    /** Least-squares slope of values on seconds, per minute; samples that are not finite are dropped. */
    private fun slopePerMinute(
        seconds: DoubleArray,
        values: DoubleArray,
    ): Double {
        val ok = seconds.indices.filter { seconds[it].isFinite() && values[it].isFinite() }
        if (ok.size < 2) return Double.NaN
        val t = DoubleArray(ok.size) { seconds[ok[it]] / SECONDS_PER_MINUTE }
        val v = DoubleArray(ok.size) { values[ok[it]] }
        val tMean = NpMath.mean(t)
        val vMean = NpMath.mean(v)
        var variance = 0.0
        var covariance = 0.0
        for (i in t.indices) {
            val tc = t[i] - tMean
            variance += tc * tc
            covariance += tc * (v[i] - vMean)
        }
        return if (variance > 0.0) covariance / variance else Double.NaN
    }

    /** The sum of the positive increments of the step counter over the window; NaN when no value is finite. */
    private fun pedometerGain(rows: SensorRows): Double {
        val steps = rows.columns[0].filter { it.isFinite() }
        if (steps.isEmpty()) return Double.NaN
        var gain = 0.0
        for (i in 1 until steps.size) {
            val increment = steps[i] - steps[i - 1]
            if (increment > 0.0) gain += increment
        }
        return gain
    }
}
