package pl.thelpy.wear.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

/** Arousal test: the pure mapping of one Android sensor event ([mapAndroidSample]), without a SensorEvent. */
internal class AndroidSensorBackendTest {
    private val tsMs = 1_772_438_400_123L
    private val ts = Instant.ofEpochMilli(tsMs)

    @Test
    fun threeAxisSensorsKeepTheirAxesInOrder() {
        assertEquals(
            ImuReading(ts, TrackerKind.GYROSCOPE, 0.1f, -0.2f, 0.3f),
            mapAndroidSample(TrackerKind.GYROSCOPE, floatArrayOf(0.1f, -0.2f, 0.3f), accuracy = 3, tsMs = tsMs),
        )
    }

    @Test
    fun singleValueSensorsKeepTheirValue() {
        assertEquals(
            ScalarReading(ts, TrackerKind.PRESSURE, 1013.25f),
            mapAndroidSample(TrackerKind.PRESSURE, floatArrayOf(1013.25f), accuracy = 3, tsMs = tsMs),
        )
        assertEquals(
            ScalarReading(ts, TrackerKind.STEP_COUNTER, 4321f),
            mapAndroidSample(TrackerKind.STEP_COUNTER, floatArrayOf(4321f), accuracy = 0, tsMs = tsMs),
        )
    }

    @Test
    fun theHeartRateKeepsItsAccuracy() {
        assertEquals(
            ScalarReading(ts, TrackerKind.HEART_RATE_ANDROID, 72f, accuracy = 3),
            mapAndroidSample(TrackerKind.HEART_RATE_ANDROID, floatArrayOf(72f), accuracy = 3, tsMs = tsMs),
        )
    }

    @Test
    fun theVendorPpgKeepsTheRawBitsOfEachValue() {
        val bits = listOf(0, 1, 123_456)
        val values = bits.map { Float.fromBits(it) }.toFloatArray()

        assertEquals(
            PpgRawReading(ts, bits),
            mapAndroidSample(TrackerKind.PPG_RAW, values, accuracy = 0, tsMs = tsMs),
        )
    }

    @Test
    fun aKindOfAnotherBackendIsRefused() {
        assertThrows(IllegalArgumentException::class.java) {
            mapAndroidSample(TrackerKind.EDA, floatArrayOf(1f), accuracy = 0, tsMs = tsMs)
        }
    }
}
