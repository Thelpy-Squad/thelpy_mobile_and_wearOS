package pl.thelpy.wear.arousal

import pl.thelpy.wear.arousal.engine.RawBuffer
import pl.thelpy.wear.arousal.engine.RawStream
import pl.thelpy.wear.raw.formatDecimal
import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.ImuReading
import pl.thelpy.wear.sensing.PpgRawReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.ScalarReading
import pl.thelpy.wear.sensing.SensorReading
import pl.thelpy.wear.sensing.TrackerKind
import kotlin.math.abs

/*
 * Arousal field test (debug builds only): the model's inputs from the watch readings. A value enters the buffer as the
 * raw CSV row holds it (4 decimals, `RawRows.kt`), so the watch computes on the file's numbers. Pure: no Android types.
 */

/** Four decimals: the precision of the raw files. */
private const val SCALE = 10_000L

/** From this magnitude the scaled value leaves a double's exact integer range: RawRows takes its BigDecimal path. */
private const val FAST_LIMIT = 1e11

/** Maps readings to the model's raw streams and tells which readings the raw files keep (spec §4.2). */
internal object ReadingMapper {
    /** The value exactly as the raw CSV holds it, parsed as a double: equal to rawRows(...)'s text .toDouble(). */
    fun rawValue(value: Float): Double {
        val v = value.toDouble()
        if (abs(v) >= FAST_LIMIT) return formatDecimal(value).toDouble()
        // Division of an exact integer by 10 000 is correctly rounded: the same double as parsing the decimal text.
        // `+ 0.0` turns -0.0 into 0.0, as the file writes `0`.
        return Math.round(v * SCALE) / SCALE.toDouble() + 0.0
    }

    /** Adds the reading's model inputs to [buffer]; false when it carries none (other kinds, non-finite values). */
    fun addTo(
        buffer: RawBuffer,
        reading: SensorReading,
    ): Boolean {
        val ts = reading.ts.toEpochMilli()
        return when (reading) {
            is ImuReading -> {
                addImu(buffer, ts, reading)
            }

            is AccelReading -> {
                addAxes(buffer, RawStream.ACC_S, ts, floatArrayOf(reading.x, reading.y, reading.z))
            }

            is ScalarReading -> {
                addScalar(buffer, ts, reading)
            }

            is PpgReading -> {
                buffer.add1(RawStream.PPG, ts, reading.green.toDouble())
                true
            }

            else -> {
                false
            }
        }
    }

    /** Same as rawRows(reading).isNotEmpty(), without building strings (the RawRecorder keeps a minute only then). */
    fun writesRawRow(reading: SensorReading): Boolean =
        when (reading) {
            is ImuReading -> imuStream(reading.kind) != null && allFinite(reading.x, reading.y, reading.z)
            is AccelReading -> allFinite(reading.x, reading.y, reading.z)
            is ScalarReading -> rawScalarKind(reading.kind) && reading.value.isFinite()
            is PpgRawReading -> reading.values.isNotEmpty()
            is HrReading -> reading.bpm != null || reading.ibiMs.isNotEmpty()
            is EdaReading -> reading.value.isFinite()
            is PpgReading -> true
        }

    /** Spec §2.7: an HrReading with bpm != null && bpm > 0 && (hrStatus == null || hrStatus > 0). */
    fun isValidHeartRate(reading: SensorReading): Boolean =
        reading is HrReading && (reading.bpm ?: 0) > 0 && (reading.hrStatus?.let { it > 0 } ?: true)

    private fun addImu(
        buffer: RawBuffer,
        ts: Long,
        reading: ImuReading,
    ): Boolean {
        val stream = imuStream(reading.kind) ?: return false
        return addAxes(buffer, stream, ts, floatArrayOf(reading.x, reading.y, reading.z))
    }

    /** Adds the three axes of one sample to [stream]; false (nothing added) when one of them is not finite. */
    private fun addAxes(
        buffer: RawBuffer,
        stream: RawStream,
        ts: Long,
        axes: FloatArray,
    ): Boolean {
        if (!axes.all { it.isFinite() }) return false
        buffer.add3(stream, ts, rawValue(axes[0]), rawValue(axes[1]), rawValue(axes[2]))
        return true
    }

    private fun addScalar(
        buffer: RawBuffer,
        ts: Long,
        reading: ScalarReading,
    ): Boolean {
        val stream = scalarStream(reading.kind)
        if (stream == null || !reading.value.isFinite()) return false
        buffer.add1(stream, ts, rawValue(reading.value))
        return true
    }

    /** The stream of an accelerometer, gyroscope or gravity sample (the kinds RawRows writes). */
    private fun imuStream(kind: TrackerKind): RawStream? =
        when (kind) {
            TrackerKind.ANDROID_ACCELEROMETER -> RawStream.ACC
            TrackerKind.GYROSCOPE -> RawStream.GYR
            TrackerKind.GRAVITY -> RawStream.GRAV
            else -> null
        }

    /** The stream of a single-value sample the model reads: pressure, light and steps. */
    private fun scalarStream(kind: TrackerKind): RawStream? =
        when (kind) {
            TrackerKind.PRESSURE -> RawStream.PRS
            TrackerKind.LIGHT -> RawStream.LUX
            TrackerKind.STEP_COUNTER -> RawStream.STP
            else -> null
        }

    /** The scalar kinds RawRows writes a row for: the model's three and the platform heart rate (`hra`). */
    private fun rawScalarKind(kind: TrackerKind): Boolean =
        when (kind) {
            TrackerKind.PRESSURE, TrackerKind.LIGHT, TrackerKind.STEP_COUNTER, TrackerKind.HEART_RATE_ANDROID -> true
            else -> false
        }
}

private fun allFinite(
    x: Float,
    y: Float,
    z: Float,
): Boolean = x.isFinite() && y.isFinite() && z.isFinite()
