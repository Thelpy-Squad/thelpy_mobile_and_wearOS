@file:Suppress("TooManyFunctions") // One reader per reading type, the row builder and the number formatting.

package pl.thelpy.wear.raw

import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.ImuReading
import pl.thelpy.wear.sensing.PpgRawReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.ScalarReading
import pl.thelpy.wear.sensing.SensorReading
import pl.thelpy.wear.sensing.TrackerKind
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/*
 * Arousal test (feat/arousal-test): the CSV rows of the raw watch files, format fixed by
 * `uni-ml-project/docs/test-export-format.md`, section "raw files, one watch minute". Pure: no Android types, no I/O.
 * The recorder ([RawRecorder]) writes what [appendRows] appends.
 */

/** Header line of every raw file: 18 columns. */
internal const val RAW_HEADER: String = "stream,ts,v0,v1,v2,v3,v4,v5,v6,v7,v8,v9,v10,v11,v12,v13,v14,v15"

/** Value columns after `stream` and `ts`. */
private const val VALUE_COLUMNS = 16

/** Four decimals: the format's precision. */
private const val DECIMALS = 4

private const val SCALE = 10_000L

/** The base of the decimal digits written after the point. */
private const val DECIMAL_BASE = 10L

/** Value columns of a three-axis sample. */
private const val AXES = 3

/** Below this magnitude `value * SCALE` fits a double's exact integer range; larger values take the BigDecimal path. */
private const val FAST_LIMIT = 1e11

/** Starting size of the builder a row is built in: a row is about 80 characters. */
internal const val RAW_ROW_CAPACITY = 96

/**
 * Appends the rows of [reading] to [out], each with its newline, and returns how many were written (0 when there is
 * nothing to write). A row is built in [line], which the caller reuses for every reading, so no value allocates; a
 * row goes to [out] in one append. A row with a non-finite value is dropped as a whole. `ts` is epoch milliseconds
 * (the reading's own timestamp).
 */
internal fun appendRows(
    reading: SensorReading,
    out: Appendable,
    line: StringBuilder = StringBuilder(RAW_ROW_CAPACITY),
): Int {
    val ts = reading.ts.toEpochMilli()
    return when (reading) {
        is ImuReading -> {
            val stream = imuStream(reading.kind)
            if (stream == null || !areFinite(reading.x, reading.y, reading.z)) {
                0
            } else {
                start(line, stream, ts)
                decimalColumn(line, reading.x)
                decimalColumn(line, reading.y)
                decimalColumn(line, reading.z)
                endRow(out, line, AXES)
            }
        }

        is ScalarReading -> {
            scalarRows(reading, ts, out, line)
        }

        is PpgRawReading -> {
            ppgRawRows(reading, ts, out, line)
        }

        is AccelReading -> {
            if (areFinite(reading.x, reading.y, reading.z)) {
                start(line, "acc_s", ts)
                decimalColumn(line, reading.x)
                decimalColumn(line, reading.y)
                decimalColumn(line, reading.z)
                endRow(out, line, AXES)
            } else {
                0
            }
        }

        is HrReading -> {
            hrRows(reading, ts, out, line)
        }

        is EdaReading -> {
            if (reading.value.isFinite()) {
                start(line, "eda", ts)
                decimalColumn(line, reading.value)
                column(line, reading.status)
                endRow(out, line, 2)
            } else {
                0
            }
        }

        is PpgReading -> {
            start(line, "ppg", ts)
            column(line, reading.green)
            column(line, reading.status)
            endRow(out, line, 2)
        }
    }
}

/** The rows of [reading] as separate strings, without newlines (for tests: [appendRows] written to a string). */
internal fun rawRows(reading: SensorReading): List<String> {
    val text = StringBuilder().also { appendRows(reading, it) }.toString()
    return if (text.isEmpty()) emptyList() else text.removeSuffix("\n").split('\n')
}

/** `bat` row written when a minute closes: [level] percent, [charging] 1 or 0. */
internal fun batteryRow(
    tsMillis: Long,
    level: Int,
    charging: Boolean,
): String {
    val line = StringBuilder(RAW_ROW_CAPACITY)
    start(line, "bat", tsMillis)
    column(line, level)
    column(line, if (charging) 1 else 0)
    padRow(line, 2)
    return line.toString()
}

/**
 * Appends a finite number as the format writes it: at most four decimals, trailing zeros and a bare point dropped, no
 * exponent, `-0` written as `0`. Not `String.format`: this runs for every sample.
 */
internal fun appendDecimal(
    out: StringBuilder,
    value: Float,
) {
    val v = value.toDouble()
    if (abs(v) >= FAST_LIMIT) {
        out.append(BigDecimal(v).setScale(DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString())
    } else {
        appendFixed(out, Math.round(v * SCALE))
    }
}

/** [appendDecimal] as a string (for tests). */
internal fun formatDecimal(value: Float): String = StringBuilder().also { appendDecimal(it, value) }.toString()

/** [scaled] (value times [SCALE], rounded): the point and the trailing zeros dropped, no sign on zero. */
private fun appendFixed(
    out: StringBuilder,
    scaled: Long,
) {
    val magnitude = abs(scaled)
    if (scaled < 0) out.append('-')
    out.append(magnitude / SCALE)
    var rest = magnitude % SCALE
    if (rest == 0L) return
    out.append('.')
    // From the first decimal down; the loop stops after the last non-zero digit, when nothing is left.
    var place = SCALE / DECIMAL_BASE
    while (rest != 0L) {
        out.append('0' + (rest / place).toInt())
        rest %= place
        place /= DECIMAL_BASE
    }
}

private fun imuStream(kind: TrackerKind): String? =
    when (kind) {
        TrackerKind.ANDROID_ACCELEROMETER -> "acc"
        TrackerKind.GYROSCOPE -> "gyr"
        TrackerKind.GRAVITY -> "grav"
        else -> null
    }

private fun scalarStream(kind: TrackerKind): String? =
    when (kind) {
        TrackerKind.PRESSURE -> "prs"
        TrackerKind.LIGHT -> "lux"
        TrackerKind.STEP_COUNTER -> "stp"
        TrackerKind.HEART_RATE_ANDROID -> "hra"
        else -> null
    }

/** `prs`, `lux`, `stp`, and `hra` (bpm and accuracy); nothing for another kind or a non-finite value. */
private fun scalarRows(
    reading: ScalarReading,
    ts: Long,
    out: Appendable,
    line: StringBuilder,
): Int {
    val stream = scalarStream(reading.kind)
    if (stream == null || !reading.value.isFinite()) return 0
    start(line, stream, ts)
    decimalColumn(line, reading.value)
    val withAccuracy = reading.kind == TrackerKind.HEART_RATE_ANDROID
    if (withAccuracy) column(line, reading.accuracy)
    return endRow(out, line, if (withAccuracy) 2 else 1)
}

/** `ppgr`: the first sixteen values as integers; no row without values. */
private fun ppgRawRows(
    reading: PpgRawReading,
    ts: Long,
    out: Appendable,
    line: StringBuilder,
): Int {
    val count = minOf(reading.values.size, VALUE_COLUMNS)
    if (count == 0) return 0
    start(line, "ppgr", ts)
    for (i in 0 until count) column(line, reading.values[i])
    return endRow(out, line, count)
}

/** `hr` only when the data point has a bpm; one `ibi` row per interval, all with the data point's timestamp. */
private fun hrRows(
    reading: HrReading,
    ts: Long,
    out: Appendable,
    line: StringBuilder,
): Int {
    var rows = 0
    val bpm = reading.bpm
    if (bpm != null) {
        start(line, "hr", ts)
        column(line, bpm)
        column(line, reading.hrStatus)
        rows += endRow(out, line, 2)
    }
    for (i in reading.ibiMs.indices) {
        start(line, "ibi", ts)
        column(line, reading.ibiMs[i])
        column(line, reading.ibiStatus[i])
        rows += endRow(out, line, 2)
    }
    return rows
}

private fun areFinite(
    x: Float,
    y: Float,
    z: Float,
): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

/** Starts a row in [line]: the stream, then the timestamp. */
private fun start(
    line: StringBuilder,
    stream: String,
    ts: Long,
) {
    line.setLength(0)
    line.append(stream).append(',').append(ts)
}

/** One value column: a comma, then the value. */
private fun column(
    line: StringBuilder,
    value: Int,
) {
    line.append(',').append(value)
}

/** One value column that may be missing: a comma, then the value when there is one. */
private fun column(
    line: StringBuilder,
    value: Int?,
) {
    line.append(',')
    if (value != null) line.append(value)
}

private fun decimalColumn(
    line: StringBuilder,
    value: Float,
) {
    line.append(',')
    appendDecimal(line, value)
}

/** Pads the row in [line] after [values] value columns, then appends it with its newline to [out]: one row written. */
private fun endRow(
    out: Appendable,
    line: StringBuilder,
    values: Int,
): Int {
    padRow(line, values)
    line.append('\n')
    out.append(line)
    return 1
}

/** Empty fields for the value columns after [values]: every row has sixteen of them. */
private fun padRow(
    line: StringBuilder,
    values: Int,
) {
    repeat(VALUE_COLUMNS - values) { line.append(',') }
}
