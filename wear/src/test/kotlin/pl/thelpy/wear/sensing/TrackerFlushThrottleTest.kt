package pl.thelpy.wear.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

internal class TrackerFlushThrottleTest {
    private val throttle = TrackerFlushThrottle(Duration.ofSeconds(10))

    @Test
    fun firstDeliveryFlushesThenOncePerInterval() {
        assertTrue(throttle.shouldFlush(nowMs = 1_000))
        assertFalse(throttle.shouldFlush(nowMs = 5_000))
        assertFalse(throttle.shouldFlush(nowMs = 10_999))
        assertTrue(throttle.shouldFlush(nowMs = 11_000))
    }

    @Test
    fun accelerometerEveryTwelveSecondsFlushesEachTimeWellInsideTheSdkBuffer() {
        // The SDK keeps about 35 heart rate points with the screen off; a flush every 12 s loses none.
        val flushes = (0 until 10).count { throttle.shouldFlush(nowMs = it * 12_000L) }
        assertEquals(10, flushes)
    }

    @Test
    fun resetAllowsAnImmediateFlush() {
        assertTrue(throttle.shouldFlush(nowMs = 1_000))
        throttle.reset()
        assertTrue(throttle.shouldFlush(nowMs = 2_000))
    }
}
