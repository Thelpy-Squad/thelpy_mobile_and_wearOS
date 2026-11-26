package pl.thelpy.wear.debug

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.sensing.TrackerKind
import java.time.Duration
import java.time.Instant

/** W-011 debug panel: readings per tracker in the last complete minute of the clock. */
internal class DebugSampleRatesTest {
    private val clock = TestClock(Instant.parse("2026-10-23T12:00:00Z"))
    private val rates = DebugSampleRates(clock)

    /** Every tracker's rate: [heartRate], [eda] and [accelerometer] as given, the arousal test's kinds at 0. */
    private fun ratesOf(
        heartRate: Int,
        eda: Int,
        accelerometer: Int,
    ): Map<TrackerKind, Int> =
        TrackerKind.entries.associateWith { 0 } +
            mapOf(
                TrackerKind.HEART_RATE to heartRate,
                TrackerKind.EDA to eda,
                TrackerKind.ACCELEROMETER to accelerometer,
            )

    @Test
    fun showsTheLastCompleteMinute() {
        repeat(3) { rates.count(TrackerKind.HEART_RATE) }
        repeat(25) { rates.count(TrackerKind.ACCELEROMETER) }
        // The running minute is not shown yet.
        assertEquals(ratesOf(heartRate = 0, eda = 0, accelerometer = 0), rates.perMinute())

        clock.advanceBy(Duration.ofSeconds(61))
        rates.count(TrackerKind.EDA)

        assertEquals(ratesOf(heartRate = 3, eda = 0, accelerometer = 25), rates.perMinute())
    }

    @Test
    fun aQuietMinuteCountsAsZero() {
        repeat(4) { rates.count(TrackerKind.EDA) }
        clock.advanceBy(Duration.ofMinutes(1))
        assertEquals(4, rates.perMinute().getValue(TrackerKind.EDA))

        clock.advanceBy(Duration.ofMinutes(2))
        assertEquals(0, rates.perMinute().getValue(TrackerKind.EDA))
    }
}
