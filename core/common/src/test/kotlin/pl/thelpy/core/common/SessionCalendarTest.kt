package pl.thelpy.core.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import pl.thelpy.core.model.Session
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.core.testing.jvm.WARSAW
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

class SessionCalendarTest {
    private val clock = TestClock()
    private val calendar = SessionCalendar(clock)

    /** Weekly Thursday 17:00 sessions of persona P-27 around 2026-03-05. */
    private val feb26 = session("feb26", LocalDateTime.of(2026, 2, 26, 17, 0))
    private val mar05 = session("mar05", LocalDateTime.of(2026, 3, 5, 17, 0))
    private val mar12 = session("mar12", LocalDateTime.of(2026, 3, 12, 17, 0))
    private val weekly = listOf(mar12, feb26, mar05) // deliberately unsorted

    @Nested
    inner class SessionAtFivePm {
        @Test
        fun at1659_nextIsTodaysSession() {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 16, 59))

            assertEquals(mar05, calendar.nextSession(weekly))
            assertEquals(feb26, calendar.previousSession(weekly))
            assertTrue(calendar.isSessionDay(weekly))
            assertEquals(mar05, calendar.sessionOn(weekly))
        }

        @Test
        fun at1700_todaysSessionHasStarted() {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 0))

            assertEquals(mar12, calendar.nextSession(weekly))
            assertEquals(mar05, calendar.previousSession(weekly))
        }

        @Test
        fun at1701_nextIsFollowingSession_butItIsStillSessionDay() {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 1))

            assertEquals(mar12, calendar.nextSession(weekly))
            assertEquals(mar05, calendar.previousSession(weekly))
            assertTrue(calendar.isSessionDay(weekly))
            assertEquals(mar05, calendar.sessionOn(weekly))
        }

        @Test
        fun dayBeforeAndAfter_areNotSessionDays() {
            assertFalse(calendar.isSessionDay(weekly, LocalDate.of(2026, 3, 4)))
            assertFalse(calendar.isSessionDay(weekly, LocalDate.of(2026, 3, 6)))
        }
    }

    @Nested
    inner class Cycles {
        @Test
        fun cycle_runsFromPreviousToNextSessionStart() {
            clock.setTo(LocalDateTime.of(2026, 3, 9, 12, 0))

            val cycle = calendar.cycleAt(weekly)

            assertEquals(mar05, cycle.previousSession)
            assertEquals(mar12, cycle.nextSession)
            assertEquals(mar05.startsAt, cycle.start)
            assertEquals(mar12.startsAt, cycle.end)
        }

        @Test
        fun cycle_includesStartAndExcludesEnd() {
            val cycle = calendar.cycleAt(weekly, at = mar05.startsAt)

            assertTrue(mar05.startsAt in cycle)
            assertTrue(mar12.startsAt.minusNanos(1) in cycle)
            assertFalse(mar12.startsAt in cycle)
            assertFalse(mar05.startsAt.minusNanos(1) in cycle)
        }

        @Test
        fun sessionStart_switchesToTheNextCycle() {
            val before = calendar.cycleAt(weekly, at = mar05.startsAt.minusSeconds(60))
            val after = calendar.cycleAt(weekly, at = mar05.startsAt.plusSeconds(60))

            assertEquals(feb26.startsAt, before.start)
            assertEquals(mar05.startsAt, before.end)
            assertEquals(mar05.startsAt, after.start)
            assertEquals(mar12.startsAt, after.end)
        }

        @Test
        fun beforeFirstSession_cycleHasNoStart() {
            val cycle = calendar.cycleAt(weekly, at = feb26.startsAt.minusSeconds(1))

            assertNull(cycle.start)
            assertEquals(feb26.startsAt, cycle.end)
            assertTrue(Instant.EPOCH in cycle)
        }

        @Test
        fun afterLastSession_cycleHasNoEnd() {
            val cycle = calendar.cycleAt(weekly, at = mar12.startsAt.plusSeconds(1))

            assertEquals(mar12.startsAt, cycle.start)
            assertNull(cycle.end)
            assertNull(calendar.nextSession(weekly, mar12.startsAt))
        }

        @Test
        fun noSessions() {
            assertNull(calendar.nextSession(emptyList()))
            assertNull(calendar.previousSession(emptyList()))
            assertFalse(calendar.isSessionDay(emptyList()))
            assertEquals(Cycle(null, null), calendar.cycleAt(emptyList()))
        }

        @Test
        fun twoSessionsOnOneDay_sessionOnReturnsTheEarlier() {
            val morning = session("morning", LocalDateTime.of(2026, 3, 5, 9, 0))

            assertEquals(morning, calendar.sessionOn(weekly + morning, LocalDate.of(2026, 3, 5)))
        }
    }

    @Nested
    inner class SpringForward {
        // 2026-03-29 (last Sunday of March): 02:00 CET → 03:00 CEST.
        private val sundayDst = session("dst", LocalDateTime.of(2026, 3, 29, 17, 0))
        private val nextSunday = session("next", LocalDateTime.of(2026, 4, 5, 17, 0))
        private val sundays = listOf(sundayDst, nextSunday)

        @Test
        fun sessionAtFivePmOnDstDay_isAtCestOffset() {
            assertEquals(Instant.parse("2026-03-29T15:00:00Z"), sundayDst.startsAt)
        }

        @Test
        fun at1659And1701_onDstDay() {
            clock.setTo(LocalDateTime.of(2026, 3, 29, 16, 59))
            assertEquals(sundayDst, calendar.nextSession(sundays))

            clock.setTo(LocalDateTime.of(2026, 3, 29, 17, 1))
            assertEquals(nextSunday, calendar.nextSession(sundays))
            assertTrue(calendar.isSessionDay(sundays))
        }

        @Test
        fun acrossTheGap_nextSessionIsUnchanged() {
            clock.setTo(LocalDateTime.of(2026, 3, 29, 1, 59))
            assertEquals(sundayDst, calendar.nextSession(sundays))
            assertEquals(LocalDate.of(2026, 3, 29), calendar.today())

            clock.advanceBy(Duration.ofMinutes(2)) // 01:59 CET + 2 min = 03:01 CEST
            assertEquals(LocalDateTime.of(2026, 3, 29, 3, 1), clock.localDateTime())
            assertEquals(sundayDst, calendar.nextSession(sundays))
            assertTrue(calendar.isSessionDay(sundays))
        }

        @Test
        fun weeklyTimeIsKeptInLocalTime_notUtc() {
            // Thursday 17:00 CET = 16:00Z, Thursday 17:00 CEST = 15:00Z.
            val beforeDst = session("thu-cet", LocalDateTime.of(2026, 3, 26, 17, 0))
            val afterDst = session("thu-cest", LocalDateTime.of(2026, 4, 2, 17, 0))
            val thursdays = listOf(beforeDst, afterDst)

            clock.setTo(LocalDateTime.of(2026, 4, 2, 16, 59)) // 14:59Z
            assertEquals(afterDst, calendar.nextSession(thursdays))

            clock.setTo(LocalDateTime.of(2026, 4, 2, 17, 1)) // 15:01Z
            assertNull(calendar.nextSession(thursdays))
            assertEquals(afterDst, calendar.previousSession(thursdays))
        }

        @Test
        fun sessionDayUsesWarsawDate_notUtcDate() {
            // Monday 2026-03-30 00:30 CEST = Sunday 2026-03-29 22:30Z.
            val earlyMonday = session("early", LocalDateTime.of(2026, 3, 30, 0, 30))
            assertEquals(Instant.parse("2026-03-29T22:30:00Z"), earlyMonday.startsAt)

            assertTrue(calendar.isSessionDay(listOf(earlyMonday), LocalDate.of(2026, 3, 30)))
            assertFalse(calendar.isSessionDay(listOf(earlyMonday), LocalDate.of(2026, 3, 29)))
        }
    }

    @Nested
    inner class FallBack {
        // 2026-10-25 (last Sunday of October): 03:00 CEST → 02:00 CET, 02:00–02:59 happens twice.
        private val sundayDst = session("dst", LocalDateTime.of(2026, 10, 25, 17, 0))
        private val nextSunday = session("next", LocalDateTime.of(2026, 11, 1, 17, 0))
        private val sundays = listOf(sundayDst, nextSunday)

        @Test
        fun sessionAtFivePmOnDstDay_isAtCetOffset() {
            assertEquals(Instant.parse("2026-10-25T16:00:00Z"), sundayDst.startsAt)
        }

        @Test
        fun at1659And1701_onDstDay() {
            clock.setTo(LocalDateTime.of(2026, 10, 25, 16, 59))
            assertEquals(sundayDst, calendar.nextSession(sundays))
            assertTrue(calendar.isSessionDay(sundays))

            clock.setTo(LocalDateTime.of(2026, 10, 25, 17, 1))
            assertEquals(nextSunday, calendar.nextSession(sundays))
            assertEquals(sundayDst, calendar.previousSession(sundays))
            assertTrue(calendar.isSessionDay(sundays))
        }

        @Test
        fun weeklyTimeIsKeptInLocalTime_notUtc() {
            // Thursday 17:00 CEST = 15:00Z, Thursday 17:00 CET = 16:00Z.
            val beforeDst = session("thu-cest", LocalDateTime.of(2026, 10, 22, 17, 0))
            val afterDst = session("thu-cet", LocalDateTime.of(2026, 10, 29, 17, 0))
            val thursdays = listOf(beforeDst, afterDst)

            clock.setTo(LocalDateTime.of(2026, 10, 29, 16, 59)) // 15:59Z, after "17:00 CEST"
            assertEquals(afterDst, calendar.nextSession(thursdays))
            assertEquals(beforeDst, calendar.previousSession(thursdays))

            clock.setTo(LocalDateTime.of(2026, 10, 29, 17, 1))
            assertNull(calendar.nextSession(thursdays))
        }

        @Test
        fun repeatedHour_isOrderedByInstant() {
            // 02:45 in the first (CEST) pass = 00:45Z; "now" is 02:30 in the second (CET) pass = 01:30Z.
            val repeated = Session("rep", Instant.parse("2026-10-25T00:45:00Z"), durationMinutes = 50)
            clock.setTo(Instant.parse("2026-10-25T01:30:00Z"))
            assertEquals(LocalDateTime.of(2026, 10, 25, 2, 30), clock.localDateTime())

            assertNull(calendar.nextSession(listOf(repeated)))
            assertEquals(repeated, calendar.previousSession(listOf(repeated)))
            assertTrue(calendar.isSessionDay(listOf(repeated)))
        }
    }

    @Test
    fun clockInAnotherZone_stillUsesWarsawDates() {
        // 2026-03-05 00:30 Warsaw = 2026-03-04 23:30Z.
        clock.setTo(LocalDateTime.of(2026, 3, 5, 0, 30))
        val utcCalendar = SessionCalendar(clock.withZone(ZoneOffset.UTC))

        assertEquals(LocalDate.of(2026, 3, 5), utcCalendar.today())
        assertTrue(utcCalendar.isSessionDay(weekly))
    }

    private fun session(
        id: String,
        warsawStart: LocalDateTime,
    ): Session = Session(id, ZonedDateTime.of(warsawStart, WARSAW).toInstant(), durationMinutes = 50)
}
