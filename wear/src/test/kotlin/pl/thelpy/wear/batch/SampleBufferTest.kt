package pl.thelpy.wear.batch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.ImuReading
import pl.thelpy.wear.sensing.PpgRawReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.ScalarReading
import pl.thelpy.wear.sensing.TrackerKind
import java.time.Instant

/** Arousal test: the new readings are not batch samples, so the 60 s batches are the same with them mixed in. */
internal class SampleBufferTest {
    private val ts = Instant.parse("2026-11-25T08:00:00Z")
    private val buffer = SampleBuffer()

    @Test
    fun theArousalReadingsAreIgnored() {
        buffer.add(ImuReading(ts, TrackerKind.GYROSCOPE, 1f, 2f, 3f))
        buffer.add(ScalarReading(ts, TrackerKind.LIGHT, 300f))
        buffer.add(PpgRawReading(ts, listOf(1, 2)))
        buffer.add(PpgReading(ts, 5, status = 0))

        assertTrue(buffer.isEmpty)
        assertEquals(WindowSamples(emptyList(), emptyList(), emptyList()), buffer.drain())
    }

    @Test
    fun theBatchSamplesAreTheSameWithTheArousalReadingsMixedIn() {
        buffer.add(HrReading(ts, listOf(812), listOf(0), bpm = 70, hrStatus = 1))
        buffer.add(ImuReading(ts, TrackerKind.ANDROID_ACCELEROMETER, 0f, 0f, 9.8f))
        buffer.add(EdaReading(ts, 2f, status = 0))
        buffer.add(PpgRawReading(ts, listOf(3)))

        val samples = buffer.drain()

        assertEquals(listOf(812), samples.ibi.map { it.ms })
        assertEquals(listOf(2f), samples.eda.map { it.value })
        assertTrue(samples.motion.isEmpty())
    }
}
