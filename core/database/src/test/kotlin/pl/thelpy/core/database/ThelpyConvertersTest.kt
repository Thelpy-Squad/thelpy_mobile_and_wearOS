package pl.thelpy.core.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class ThelpyConvertersTest {
    private val converters = ThelpyConverters()

    @Test
    fun daysOfWeekAreStoredInWeekOrder() {
        val days = setOf(DayOfWeek.THURSDAY, DayOfWeek.MONDAY)

        assertEquals("MONDAY,THURSDAY", converters.daysToString(days))
        assertEquals(days, converters.stringToDays("MONDAY,THURSDAY"))
        assertEquals("", converters.daysToString(emptySet()))
        assertEquals(emptySet<DayOfWeek>(), converters.stringToDays(""))
    }

    @Test
    fun timesDatesAndInstantsRoundTrip() {
        val instant = Instant.parse("2026-03-02T08:00:00.123Z")
        assertEquals(instant, converters.millisToInstant(converters.instantToMillis(instant)))
        assertEquals("2026-03-02", converters.dateToString(LocalDate.of(2026, 3, 2)))
        assertEquals(LocalDate.of(2026, 3, 2), converters.stringToDate("2026-03-02"))
        assertEquals("20:00", converters.timeToString(LocalTime.of(20, 0)))
        assertEquals(LocalTime.of(20, 0), converters.stringToTime("20:00"))
    }

    @Test
    fun nullsStayNull() {
        assertNull(converters.instantToMillis(null))
        assertNull(converters.millisToInstant(null))
        assertNull(converters.dateToString(null))
        assertNull(converters.stringToDate(null))
        assertNull(converters.timeToString(null))
        assertNull(converters.stringToTime(null))
    }
}
