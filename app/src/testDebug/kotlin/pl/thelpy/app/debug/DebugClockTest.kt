package pl.thelpy.app.debug

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class DebugClockTest {
    private val system = TestClock()
    private val clock = DebugClock.forTest(system)

    @Test
    fun followsTheSystemClockUntilOverridden() {
        assertEquals(system.instant(), clock.instant())
        assertEquals(WARSAW_ZONE, clock.zone)

        system.advanceBy(Duration.ofMinutes(5))
        assertEquals(system.instant(), clock.instant())
    }

    @Test
    fun setToKeepsTicking() {
        val target = Instant.parse("2026-03-05T15:30:00Z")

        clock.setTo(target)
        assertEquals(target, clock.instant())

        system.advanceBy(Duration.ofMinutes(10))
        assertEquals(target.plus(Duration.ofMinutes(10)), clock.instant())
    }

    @Test
    fun shiftAndReset() {
        clock.shiftBy(Duration.ofDays(1))
        clock.shiftBy(Duration.ofHours(1))
        assertEquals(Duration.ofHours(25), clock.offset.value)
        assertEquals(system.instant().plus(Duration.ofHours(25)), clock.instant())

        clock.reset()
        assertEquals(Duration.ZERO, clock.offset.value)
        assertEquals(system.instant(), clock.instant())
    }

    @Test
    fun withZoneReadsTheSameShiftedInstant() {
        clock.shiftBy(Duration.ofDays(2))

        val utc = clock.withZone(ZoneOffset.UTC)

        assertEquals(ZoneOffset.UTC, utc.zone)
        assertEquals(clock.instant(), utc.instant())
    }
}
