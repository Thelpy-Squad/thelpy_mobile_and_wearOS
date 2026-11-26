package pl.thelpy.wear.raw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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

/** Arousal test: the raw file rows (test-export-format.md, raw files section): streams, columns, formatting, drops. */
class RawRowsTest {
    private val ts = Instant.parse("2026-11-25T08:00:00.812Z")

    @Test
    fun theHeaderHasEighteenColumns() {
        assertEquals(18, RAW_HEADER.split(",").size)
        assertEquals("stream", RAW_HEADER.substringBefore(","))
        assertEquals("v15", RAW_HEADER.substringAfterLast(","))
    }

    @Test
    fun androidImuSensorsWriteTheirStreamWithThreeValues() {
        assertEquals(
            listOf(row("acc", "0.1", "9.81", "-0.5")),
            rawRows(ImuReading(ts, TrackerKind.ANDROID_ACCELEROMETER, 0.1f, 9.81f, -0.5f)),
        )
        assertEquals(
            listOf(row("gyr", "0.0012", "0", "-0.02")),
            rawRows(ImuReading(ts, TrackerKind.GYROSCOPE, 0.0012f, 0f, -0.02f)),
        )
        assertEquals(
            listOf(row("grav", "0", "0", "9.8067")),
            rawRows(ImuReading(ts, TrackerKind.GRAVITY, 0f, 0f, 9.8067f)),
        )
    }

    @Test
    fun androidScalarSensorsWriteTheirStreams() {
        assertEquals(listOf(row("prs", "1013.25")), rawRows(ScalarReading(ts, TrackerKind.PRESSURE, 1013.25f)))
        assertEquals(listOf(row("lux", "120.5")), rawRows(ScalarReading(ts, TrackerKind.LIGHT, 120.5f)))
        assertEquals(listOf(row("stp", "4321")), rawRows(ScalarReading(ts, TrackerKind.STEP_COUNTER, 4321f)))
    }

    @Test
    fun androidHeartRateWritesBpmAndAccuracyWithAnEmptyAccuracyWhenAbsent() {
        assertEquals(
            listOf(row("hra", "71.4", "3")),
            rawRows(ScalarReading(ts, TrackerKind.HEART_RATE_ANDROID, 71.4f, accuracy = 3)),
        )
        assertEquals(listOf(row("hra", "71.4", "")), rawRows(ScalarReading(ts, TrackerKind.HEART_RATE_ANDROID, 71.4f)))
    }

    @Test
    fun theRawPpgSensorWritesItsIntsAndNeverMoreThanSixteen() {
        val eighteen = (1..18).toList()
        assertEquals(
            listOf(row("ppgr", *(1..16).map(Int::toString).toTypedArray())),
            rawRows(PpgRawReading(ts, eighteen)),
        )
        assertEquals(listOf(row("ppgr", "7", "0", "2097152")), rawRows(PpgRawReading(ts, listOf(7, 0, 2_097_152))))
        assertEquals(emptyList<String>(), rawRows(PpgRawReading(ts, emptyList())))
    }

    @Test
    fun theSamsungAccelerometerWritesAccS() {
        assertEquals(listOf(row("acc_s", "0.12", "-9.8", "0.03")), rawRows(AccelReading(ts, 0.12f, -9.8f, 0.03f)))
    }

    @Test
    fun aHeartRateDataPointWritesOneHrRowAndOneIbiRowPerInterval() {
        val rows =
            rawRows(HrReading(ts, ibiMs = listOf(812, 790), ibiStatus = listOf(0, 1), bpm = 72, hrStatus = 1))

        assertEquals(
            listOf(row("hr", "72", "1"), row("ibi", "812", "0"), row("ibi", "790", "1")),
            rows,
        )
    }

    @Test
    fun anHrRowIsOmittedWithoutBpmButTheIntervalsStay() {
        val rows = rawRows(HrReading(ts, ibiMs = listOf(812), ibiStatus = listOf(0)))

        assertEquals(listOf(row("ibi", "812", "0")), rows)
    }

    @Test
    fun samsungEdaAndPpgWriteValueAndStatus() {
        assertEquals(listOf(row("eda", "0.75", "")), rawRows(EdaReading(ts, 0.75f, status = null)))
        assertEquals(listOf(row("eda", "0.75", "2")), rawRows(EdaReading(ts, 0.75f, status = 2)))
        assertEquals(listOf(row("ppg", "1234", "0")), rawRows(PpgReading(ts, green = 1234, status = 0)))
    }

    @Test
    fun aRowWithANonFiniteValueIsDroppedAsAWhole() {
        val readings: List<SensorReading> =
            listOf(
                ImuReading(ts, TrackerKind.GYROSCOPE, 0f, Float.NaN, 0f),
                ScalarReading(ts, TrackerKind.PRESSURE, Float.POSITIVE_INFINITY),
                ScalarReading(ts, TrackerKind.HEART_RATE_ANDROID, Float.NaN, accuracy = 3),
                AccelReading(ts, 0f, 0f, Float.NEGATIVE_INFINITY),
                EdaReading(ts, Float.NaN, status = 0),
            )

        readings.forEach { assertEquals(emptyList<String>(), rawRows(it)) }
    }

    @Test
    fun everyRowHasEighteenColumns() {
        val readings: List<SensorReading> =
            listOf(
                ImuReading(ts, TrackerKind.ANDROID_ACCELEROMETER, 1f, 2f, 3f),
                ScalarReading(ts, TrackerKind.STEP_COUNTER, 5f),
                PpgRawReading(ts, listOf(1, 2)),
                AccelReading(ts, 1f, 2f, 3f),
                HrReading(ts, ibiMs = listOf(800), ibiStatus = listOf(0), bpm = 60, hrStatus = null),
                EdaReading(ts, 1f, null),
                PpgReading(ts, 2, null),
            )

        readings.flatMap(::rawRows).forEach { line ->
            assertEquals(line, 17, line.count { it == ',' })
        }
    }

    @Test
    fun theTimestampIsTheReadingsOwnEpochMilliseconds() {
        val rows = rawRows(ScalarReading(ts, TrackerKind.LIGHT, 1f))

        assertTrue(rows.single().startsWith("lux,${ts.toEpochMilli()},"))
    }

    @Test
    fun numbersHaveAtMostFourDecimalsAndNoTrailingZeros() {
        assertEquals("0", formatDecimal(0.00004f))
        assertEquals("-1.2346", formatDecimal(-1.23456f))
        assertEquals("12", formatDecimal(12f))
        assertEquals("0", formatDecimal(1e-9f))
        assertEquals("1007.33", formatDecimal(1007.33f))
        assertEquals("0.5", formatDecimal(0.5f))
        assertEquals("0.0001", formatDecimal(0.0001f))
        assertEquals("0", formatDecimal(-0f))
        assertEquals("0", formatDecimal(0f))
        assertEquals("-3", formatDecimal(-3f))
    }

    @Test
    fun largeNumbersAreWrittenWithoutAnExponent() {
        // Powers of two are exact floats; 2.5e11 is not (the nearest float is 249999998976).
        assertEquals("274877906944", formatDecimal(2f.pow(38)))
        assertEquals("-137438953472", formatDecimal(-(2f.pow(37))))
    }

    @Test
    fun batteryRowHasLevelAndChargingFlag() {
        assertEquals("bat,1764057600812,87,1" + ",".repeat(14), batteryRow(1_764_057_600_812L, 87, charging = true))
        assertEquals("bat,5,100,0" + ",".repeat(14), batteryRow(5L, 100, charging = false))
    }

    @Test
    fun appendRowsWritesTheGoldenRowsThroughOneSharedBuilder() {
        // The recorder's path: many readings, one output and one scratch builder reused for every row.
        val readings: List<SensorReading> =
            listOf(
                ImuReading(ts, TrackerKind.ANDROID_ACCELEROMETER, 0.1f, 9.81f, -0.5f),
                ScalarReading(ts, TrackerKind.HEART_RATE_ANDROID, 71.4f, accuracy = 3),
                PpgRawReading(ts, listOf(7, 0, 2_097_152)),
                HrReading(ts, ibiMs = listOf(812, 790), ibiStatus = listOf(0, 1), bpm = 72, hrStatus = 1),
                EdaReading(ts, 0.75f, status = null),
                ScalarReading(ts, TrackerKind.PRESSURE, Float.NaN),
            )
        val golden =
            listOf(
                row("acc", "0.1", "9.81", "-0.5"),
                row("hra", "71.4", "3"),
                row("ppgr", "7", "0", "2097152"),
                row("hr", "72", "1"),
                row("ibi", "812", "0"),
                row("ibi", "790", "1"),
                row("eda", "0.75", ""),
            )
        val out = StringBuilder()
        val line = StringBuilder(RAW_ROW_CAPACITY)
        val written = readings.sumOf { appendRows(it, out, line) }

        assertEquals(golden.size, written)
        assertEquals(golden.joinToString("") { "$it\n" }, out.toString())
    }

    @Test
    fun appendDecimalAppendsAfterWhatIsAlreadyThere() {
        val out = StringBuilder("x=")

        appendDecimal(out, -1.23456f)

        assertEquals("x=-1.2346", out.toString())
    }

    /** The expected row: the stream, the timestamp and the values, padded with empty fields to sixteen. */
    private fun row(
        stream: String,
        vararg values: String,
    ): String =
        (listOf(stream, ts.toEpochMilli().toString()) + values + List(16 - values.size) { "" }).joinToString(",")
}
