package pl.thelpy.wear.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/** Arousal test: the defaults of the readings and the tracker each one reports as ([SensorReading.kind]). */
internal class ReadingsTest {
    private val ts = Instant.parse("2026-11-25T08:00:00Z")

    @Test
    fun heartRateWithoutBpmAndStatusHasNullsSoExistingCallsStillFit() {
        val reading = HrReading(ts, listOf(800), listOf(0))

        assertNull(reading.bpm)
        assertNull(reading.hrStatus)
    }

    @Test
    fun everyReadingKnowsItsTracker() {
        assertEquals(TrackerKind.HEART_RATE, HrReading(ts, emptyList(), emptyList()).kind)
        assertEquals(TrackerKind.EDA, EdaReading(ts, 1f, status = null).kind)
        assertEquals(TrackerKind.ACCELEROMETER, AccelReading(ts, 0f, 0f, 9.8f).kind)
        assertEquals(TrackerKind.GYROSCOPE, ImuReading(ts, TrackerKind.GYROSCOPE, 0f, 0f, 0f).kind)
        assertEquals(TrackerKind.LIGHT, ScalarReading(ts, TrackerKind.LIGHT, 300f).kind)
        assertEquals(TrackerKind.PPG, PpgReading(ts, 1, status = null).kind)
        assertEquals(TrackerKind.PPG_RAW, PpgRawReading(ts, listOf(1)).kind)
    }
}
