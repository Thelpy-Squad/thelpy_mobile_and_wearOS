package pl.thelpy.core.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.core.testing.jvm.WARSAW
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

class TimeTest {
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "2026-03-02, 2026-03-02", // Monday
        "2026-03-04, 2026-03-02", // Wednesday
        "2026-03-08, 2026-03-02", // Sunday
        "2026-03-29, 2026-03-23", // Sunday, spring forward
        "2026-03-30, 2026-03-30", // Monday after spring forward
        "2026-10-25, 2026-10-19", // Sunday, fall back
        "2027-01-01, 2026-12-28", // Friday, across the year boundary
    )
    fun weekStart_isMonday(
        date: String,
        expected: String,
    ) {
        assertEquals(LocalDate.parse(expected), weekStart(LocalDate.parse(date)))
    }

    @Test
    fun warsawZone_matchesTestClock() {
        assertEquals(WARSAW, WARSAW_ZONE)
    }

    @Test
    fun today_usesWarsaw_evenForAUtcClock() {
        // 2026-03-04 00:30 CET = 2026-03-03 23:30Z.
        val clock = TestClock(LocalDateTime.of(2026, 3, 4, 0, 30))

        assertEquals(LocalDate.of(2026, 3, 4), clock.withZone(ZoneOffset.UTC).today())
        assertEquals(
            LocalDateTime.of(2026, 3, 4, 0, 30),
            clock.withZone(ZoneOffset.UTC).nowInWarsaw().toLocalDateTime(),
        )
    }

    @Test
    fun warsawDate_ofInstant() {
        assertEquals(LocalDate.of(2026, 7, 2), Instant.parse("2026-07-01T22:00:00Z").warsawDate())
        assertEquals(LocalDate.of(2026, 7, 1), Instant.parse("2026-07-01T21:59:59Z").warsawDate())
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "2026-01-15T04:59:59Z, NIGHT", // 05:59 CET
        "2026-01-15T05:00:00Z, MORNING", // 06:00 CET
        "2026-07-15T03:59:59Z, NIGHT", // 05:59 CEST
        "2026-07-15T04:00:00Z, MORNING", // 06:00 CEST
        "2026-07-15T20:00:00Z, NIGHT", // 22:00 CEST
        "2026-03-29T00:59:59Z, NIGHT", // 01:59 CET, just before spring forward
        "2026-03-29T01:00:00Z, NIGHT", // 03:00 CEST
        "2026-03-29T04:00:00Z, MORNING", // 06:00 CEST
    )
    fun partOfDay_ofInstantInWarsaw(
        instant: String,
        expected: PartOfDay,
    ) {
        assertEquals(expected, Instant.parse(instant).partOfDay())
    }
}
