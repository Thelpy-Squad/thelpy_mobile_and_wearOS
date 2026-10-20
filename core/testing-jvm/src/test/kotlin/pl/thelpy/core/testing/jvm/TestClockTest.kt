package pl.thelpy.core.testing.jvm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class TestClockTest {
    @Test
    fun defaultsToWarsawAndFixedInstant() {
        val clock = TestClock()

        assertEquals(WARSAW, clock.zone)
        assertEquals(TestClock.DEFAULT_INSTANT, Instant.now(clock))
        assertEquals(LocalDateTime.of(2026, 3, 2, 9, 0), LocalDateTime.now(clock))
    }

    @Test
    fun advanceBy_movesTime() {
        val clock = TestClock()

        clock.advanceBy(Duration.ofMinutes(90))

        assertEquals(TestClock.DEFAULT_INSTANT.plusSeconds(90 * 60), clock.instant())
        assertEquals(LocalTime.of(10, 30), LocalTime.now(clock))
    }

    @Test
    fun setTo_localDateTime_usesClockZone() {
        val clock = TestClock()

        clock.setTo(LocalDateTime.of(2026, 7, 1, 12, 0))

        // CEST = UTC+2 in July.
        assertEquals(Instant.parse("2026-07-01T10:00:00Z"), clock.instant())
        assertEquals(LocalDate.of(2026, 7, 1), LocalDate.now(clock))
    }

    @Test
    fun withZone_sharesMutableState() {
        val clock = TestClock()
        val utc = clock.withZone(ZoneOffset.UTC)

        clock.advanceBy(Duration.ofHours(1))

        assertEquals(clock.instant(), utc.instant())
        assertEquals(ZoneOffset.UTC, utc.zone)
        assertSame(clock, clock.withZone(WARSAW))
    }

    @Test
    fun springForward_lastSundayOfMarch_skipsAnHour() {
        // 2026-03-29 02:00 CET → 03:00 CEST.
        val clock = TestClock(LocalDateTime.of(2026, 3, 29, 1, 30))

        clock.advanceBy(Duration.ofHours(1))

        assertEquals(LocalDateTime.of(2026, 3, 29, 3, 30), clock.localDateTime())
    }

    @Test
    fun fallBack_lastSundayOfOctober_repeatsAnHour() {
        // 2026-10-25 03:00 CEST → 02:00 CET.
        val clock = TestClock(LocalDateTime.of(2026, 10, 25, 2, 30))

        clock.advanceBy(Duration.ofHours(1))

        assertEquals(LocalDateTime.of(2026, 10, 25, 2, 30), clock.localDateTime())
        assertEquals(Instant.parse("2026-10-25T01:30:00Z"), clock.instant())
    }
}
