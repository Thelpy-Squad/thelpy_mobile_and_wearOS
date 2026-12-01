package pl.thelpy.wear.arousal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.wear.arousal.engine.RawBuffer
import pl.thelpy.wear.arousal.engine.RawStream
import pl.thelpy.wear.raw.rawRows
import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.ImuReading
import pl.thelpy.wear.sensing.PpgRawReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.ScalarReading
import pl.thelpy.wear.sensing.SensorReading
import pl.thelpy.wear.sensing.TrackerKind
import java.time.Instant
import kotlin.math.pow
import kotlin.random.Random

class ReadingMapperTest {
    private val ts: Instant = Instant.ofEpochMilli(TEST_EPOCH_MS)

    @Test
    fun rawValueEqualsTheParsedRawRowForRandomFloats() {
        val random = Random(SEED)
        repeat(RANDOM_VALUES) {
            val magnitude = 10.0.pow(random.nextDouble(MIN_EXPONENT, MAX_EXPONENT)).toFloat()
            assertSameRawValue(if (random.nextBoolean()) -magnitude else magnitude)
        }
    }

    @Test
    fun rawValueEqualsTheParsedRawRowForEdgeValues() {
        EDGE_VALUES.forEach { assertSameRawValue(it) }
    }

    @Test
    fun rawValueEqualsTheParsedRawRowForValuesOnTheRoundingBoundary() {
        BOUNDARY_VALUES.forEach { assertSameRawValue(it) }
    }

    @Test
    fun addToPutsTheRawRowValuesInTheBuffer() {
        val buffer = RawBuffer()
        val cases: List<Pair<SensorReading, RawStream>> =
            listOf(
                ImuReading(at(1_000), TrackerKind.ANDROID_ACCELEROMETER, 0.1234f, -9.8106f, 1013.25f) to RawStream.ACC,
                ImuReading(at(2_000), TrackerKind.GYROSCOPE, 0.123456f, -1.5f, 2.00005f) to RawStream.GYR,
                ImuReading(at(3_000), TrackerKind.GRAVITY, 0.1f, 0.2f, 9.80665f) to RawStream.GRAV,
                AccelReading(at(4_000), 0.5f, -0.25f, 1.23455f) to RawStream.ACC_S,
                ScalarReading(at(5_000), TrackerKind.PRESSURE, 1013.25f) to RawStream.PRS,
                ScalarReading(at(6_000), TrackerKind.LIGHT, 300.5f) to RawStream.LUX,
                ScalarReading(at(7_000), TrackerKind.STEP_COUNTER, 12_345f) to RawStream.STP,
                PpgReading(at(8_000), 51_234, 1) to RawStream.PPG,
            )
        cases.forEach { (reading, stream) ->
            assertTrue(reading.toString(), ReadingMapper.addTo(buffer, reading))
            val table = buffer.rows(stream, reading.ts.toEpochMilli() - 1, reading.ts.toEpochMilli() + 1)
            val expected = parsedValues(reading, stream.width)
            assertEquals(1, table.size)
            assertEquals(stream.fileName, expected.size, table.columns.size)
            expected.forEachIndexed { column, value ->
                assertEquals(stream.fileName, value.toRawBits(), table.columns[column][0].toRawBits())
            }
        }
    }

    @Test
    fun gyroscopeStaysInRadiansPerSecondAtTheFileRounding() {
        val buffer = RawBuffer()
        ReadingMapper.addTo(buffer, ImuReading(at(1_000), TrackerKind.GYROSCOPE, 0.123456f, 0f, 0f))
        val table = buffer.rows(RawStream.GYR, at(0).toEpochMilli(), at(2_000).toEpochMilli())
        assertEquals(0.1235, table.columns[0][0], 0.0)
    }

    @Test
    fun nonFiniteValuesAndIgnoredKindsAddNothing() {
        val buffer = RawBuffer()
        val rejected: List<SensorReading> =
            listOf(
                ImuReading(at(1_000), TrackerKind.ANDROID_ACCELEROMETER, Float.NaN, 1f, 1f),
                AccelReading(at(2_000), 1f, Float.POSITIVE_INFINITY, 1f),
                ScalarReading(at(3_000), TrackerKind.PRESSURE, Float.NaN),
                ImuReading(at(4_000), TrackerKind.HEART_RATE, 1f, 2f, 3f),
                ScalarReading(at(5_000), TrackerKind.HEART_RATE_ANDROID, 70f, 3),
                HrReading(at(6_000), listOf(800), listOf(0), bpm = 72, hrStatus = 1),
                EdaReading(at(7_000), 0.5f, null),
                PpgRawReading(at(8_000), List(RAW_VALUES) { it }),
            )
        rejected.forEach { assertFalse(it.toString(), ReadingMapper.addTo(buffer, it)) }
        assertEquals(0, buffer.sampleCount)
    }

    @Test
    fun writesRawRowMirrorsRawRows() {
        samplesOfEveryKind().forEach { reading ->
            assertEquals(reading.toString(), rawRows(reading).isNotEmpty(), ReadingMapper.writesRawRow(reading))
        }
    }

    @Test
    fun isValidHeartRateFollowsSpec2Point7() {
        assertFalse(heartRate(bpm = null, status = 1).let(ReadingMapper::isValidHeartRate))
        assertFalse(heartRate(bpm = 0, status = null).let(ReadingMapper::isValidHeartRate))
        assertFalse(heartRate(bpm = -5, status = 1).let(ReadingMapper::isValidHeartRate))
        assertTrue(heartRate(bpm = 72, status = null).let(ReadingMapper::isValidHeartRate))
        assertTrue(heartRate(bpm = 72, status = 1).let(ReadingMapper::isValidHeartRate))
        assertFalse(heartRate(bpm = 72, status = 0).let(ReadingMapper::isValidHeartRate))
        assertFalse(heartRate(bpm = 72, status = -1).let(ReadingMapper::isValidHeartRate))
        assertFalse(ScalarReading(ts, TrackerKind.HEART_RATE_ANDROID, 72f, 3).let(ReadingMapper::isValidHeartRate))
        assertFalse(PpgReading(ts, 500, null).let(ReadingMapper::isValidHeartRate))
        assertFalse(EdaReading(ts, 1f, 1).let(ReadingMapper::isValidHeartRate))
    }

    private fun assertSameRawValue(value: Float) {
        val parsed = rawRows(ScalarReading(ts, TrackerKind.PRESSURE, value)).single().split(',')[2].toDouble()
        assertEquals("value $value", parsed.toRawBits(), ReadingMapper.rawValue(value).toRawBits())
    }

    /** The values of the one raw row of [reading], as the file holds them, first [width] of them. */
    private fun parsedValues(
        reading: SensorReading,
        width: Int,
    ): List<Double> =
        rawRows(reading)
            .single()
            .split(',')
            .drop(2)
            .take(width)
            .map { it.toDouble() }

    private fun heartRate(
        bpm: Int?,
        status: Int?,
    ): HrReading = HrReading(ts, emptyList(), emptyList(), bpm = bpm, hrStatus = status)

    private fun at(ms: Long): Instant = Instant.ofEpochMilli(TEST_EPOCH_MS + ms)

    /** One reading per shape and per kind, with finite and non-finite values, so the mirror is checked broadly. */
    private fun samplesOfEveryKind(): List<SensorReading> {
        val fixed: List<SensorReading> =
            listOf(
                HrReading(ts, emptyList(), emptyList()),
                HrReading(ts, emptyList(), emptyList(), bpm = 72, hrStatus = 1),
                HrReading(ts, emptyList(), emptyList(), bpm = null, hrStatus = 0),
                HrReading(ts, listOf(800), listOf(0)),
                HrReading(ts, listOf(800, 790), listOf(0, 1)),
                EdaReading(ts, 0.5f, null),
                EdaReading(ts, Float.NaN, 1),
                PpgRawReading(ts, emptyList()),
                PpgRawReading(ts, listOf(1, 2, 3)),
                PpgReading(ts, 512, null),
                PpgReading(ts, 0, 3),
                AccelReading(ts, 1f, 2f, 3f),
                AccelReading(ts, Float.NaN, 2f, 3f),
            )
        val byKind: List<SensorReading> =
            TrackerKind.entries.flatMap { kind ->
                listOf(
                    ImuReading(ts, kind, 1f, 2f, 3f),
                    ImuReading(ts, kind, Float.NaN, 2f, 3f),
                    ScalarReading(ts, kind, 5f),
                    ScalarReading(ts, kind, Float.POSITIVE_INFINITY, 2),
                    ScalarReading(ts, kind, 5f, 3),
                )
            }
        return fixed + byKind
    }

    private companion object {
        const val SEED = 20_241_127
        const val RANDOM_VALUES = 100_000
        const val MIN_EXPONENT = -6.0
        const val MAX_EXPONENT = 12.0
        const val RAW_VALUES = 16

        val EDGE_VALUES: List<Float> =
            listOf(
                0f,
                -0f,
                0.00005f,
                -0.00005f,
                0.00015f,
                1.23455f,
                2.5e-5f,
                1013.25f,
                99999.99f,
                1e11f,
                -1e11f,
                9.9999e10f,
                3.4e38f,
                -3.4e38f,
                Float.MAX_VALUE,
                Float.MIN_VALUE,
                -Float.MIN_VALUE,
            )

        /** Decimal values at a fifth digit of 5: the rounding boundary of the four-decimal rule. */
        val BOUNDARY_VALUES: List<Float> =
            listOf(0.12345f, 0.00025f, 3.00005f, 99.99995f, 1234.56785f, -2.00005f, -0.00035f, 7.00015f)
    }
}
