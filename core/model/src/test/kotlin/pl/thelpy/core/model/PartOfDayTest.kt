package pl.thelpy.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalTime

class PartOfDayTest {
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(
        "00:00, NIGHT",
        "05:59:59.999999999, NIGHT",
        "06:00, MORNING",
        "09:59:59.999999999, MORNING",
        "10:00, MIDDAY",
        "13:59:59.999999999, MIDDAY",
        "14:00, AFTERNOON",
        "17:59:59.999999999, AFTERNOON",
        "18:00, EVENING",
        "21:59:59.999999999, EVENING",
        "22:00, NIGHT",
        "23:59:59.999999999, NIGHT",
    )
    fun of_boundaries(
        time: String,
        expected: PartOfDay,
    ) {
        assertEquals(expected, PartOfDay.of(LocalTime.parse(time)))
    }

    @Test
    fun everyMinuteOfTheDay_belongsToExactlyTheExpectedPart() {
        var time = LocalTime.MIDNIGHT
        repeat(MINUTES_PER_DAY) {
            val part = PartOfDay.of(time)
            val hour = time.hour
            val inside =
                if (part.startHour < part.endHour) {
                    hour >= part.startHour && hour < part.endHour
                } else {
                    hour >= part.startHour || hour < part.endHour
                }
            assertEquals(true, inside, "$time mapped to $part")
            time = time.plusMinutes(1)
        }
    }

    @Test
    fun parts_coverTheDayWithoutGaps() {
        val hours = PartOfDay.entries.sumOf { (it.endHour - it.startHour + HOURS_PER_DAY) % HOURS_PER_DAY }

        assertEquals(HOURS_PER_DAY, hours)
    }

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val HOURS_PER_DAY = 24
    }
}
