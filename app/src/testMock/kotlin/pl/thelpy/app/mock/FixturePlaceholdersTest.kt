package pl.thelpy.app.mock

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDateTime

class FixturePlaceholdersTest {
    private fun resolve(
        now: LocalDateTime,
        text: String,
    ): String = FixturePlaceholders(TestClock(now)).resolve(text)

    @Test
    fun datesRelativeToToday() {
        val tuesday = LocalDateTime.of(2026, 3, 3, 10, 0)

        assertEquals("2026-03-03", resolve(tuesday, "{{today}}"))
        assertEquals("2026-03-02", resolve(tuesday, "{{today-1}}"))
        assertEquals("2026-02-01", resolve(tuesday, "{{today-30}}"))
        assertEquals("2026-03-02", resolve(tuesday, "{{weekStart}}"))
        assertEquals(
            """{"a":"2026-03-03","b":"2026-03-05"}""",
            resolve(tuesday, """{"a":"{{today}}","b":"{{nextThursday}}"}"""),
        )
    }

    @Test
    fun nextSessionIsTodayOnThursdayBeforeFivePm() {
        val thursday1659 = LocalDateTime.of(2026, 3, 5, 16, 59)

        assertEquals("2026-03-05T17:00:00+01:00", resolve(thursday1659, "{{nextSessionAt}}"))
        assertEquals("2026-02-26T17:00:00+01:00", resolve(thursday1659, "{{prevSessionAt}}"))
        assertEquals("2026-03-05", resolve(thursday1659, "{{nextThursday}}"))
    }

    @Test
    fun nextSessionMovesToNextWeekFromFivePmOnThursday() {
        val thursday1701 = LocalDateTime.of(2026, 3, 5, 17, 1)
        val thursday1700 = LocalDateTime.of(2026, 3, 5, 17, 0)

        assertEquals("2026-03-12T17:00:00+01:00", resolve(thursday1701, "{{nextSessionAt}}"))
        assertEquals("2026-03-12T17:00:00+01:00", resolve(thursday1700, "{{nextSessionAt}}"))
        assertEquals("2026-03-05T17:00:00+01:00", resolve(thursday1701, "{{prevSessionAt}}"))
        assertEquals("2026-03-12", resolve(thursday1701, "{{nextThursday}}"))
    }

    @Test
    fun sessionsKeepFivePmLocalAcrossDstChanges() {
        // Summer time starts on Sunday 2026-03-29, ends on Sunday 2026-10-25.
        val beforeSpring = LocalDateTime.of(2026, 3, 26, 18, 0)
        val beforeAutumn = LocalDateTime.of(2026, 10, 22, 18, 0)

        assertEquals("2026-04-02T17:00:00+02:00", resolve(beforeSpring, "{{nextSessionAt}}"))
        assertEquals("2026-03-26T17:00:00+01:00", resolve(beforeSpring, "{{prevSessionAt}}"))
        assertEquals("2026-10-29T17:00:00+01:00", resolve(beforeAutumn, "{{nextSessionAt}}"))
        assertEquals("2026-10-22T17:00:00+02:00", resolve(beforeAutumn, "{{prevSessionAt}}"))
    }

    @Test
    fun sessionDayPlaceholders() {
        val wednesday = LocalDateTime.of(2026, 4, 1, 9, 0)

        assertEquals("2026-04-01T17:00:00+02:00", resolve(wednesday, "{{todaySessionAt}}"))
        assertEquals("2026-03-25T17:00:00+01:00", resolve(wednesday, "{{lastWeekSessionAt}}"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun unknownPlaceholderFails() {
        resolve(LocalDateTime.of(2026, 3, 3, 10, 0), "{{tomorrow}}")
    }

    @Test(expected = IllegalArgumentException::class)
    fun offsetOnlyForToday() {
        resolve(LocalDateTime.of(2026, 3, 3, 10, 0), "{{weekStart-7}}")
    }

    @Test(expected = IllegalArgumentException::class)
    fun offsetBeyondThirtyDaysFails() {
        resolve(LocalDateTime.of(2026, 3, 3, 10, 0), "{{today-31}}")
    }
}
