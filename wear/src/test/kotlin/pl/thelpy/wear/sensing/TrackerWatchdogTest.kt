package pl.thelpy.wear.sensing

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.wear.sensing.TrackerWatchdog.Verdict
import java.time.Duration
import java.time.Instant

/** W-010: no data for 2 min → restart; at most 3 restarts per 10 min, then the error is reported (once). */
internal class TrackerWatchdogTest {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")
    private val watchdog = TrackerWatchdog().apply { onStarted(t0) }

    private fun at(seconds: Long): Instant = t0.plusSeconds(seconds)

    private fun minutes(value: Long): Long = Duration.ofMinutes(value).seconds

    @Test
    fun dataKeepsTheTrackerAlone() {
        var now = 0L
        repeat(20) {
            now += 60
            watchdog.onData(at(now))
            assertEquals(Verdict.OK, watchdog.check(at(now + 30)))
        }
    }

    @Test
    fun twoMinutesWithoutDataRestartTheTracker() {
        assertEquals(Verdict.OK, watchdog.check(at(119)))
        assertEquals(Verdict.RESTART, watchdog.check(at(120)))
        // The restart counts as a fresh start: the next one is two minutes later.
        assertEquals(Verdict.OK, watchdog.check(at(120 + 119)))
        assertEquals(Verdict.RESTART, watchdog.check(at(240)))
    }

    @Test
    fun noDataTimeoutCountsFromTheLastData() {
        watchdog.onData(at(100))
        assertEquals(Verdict.OK, watchdog.check(at(219)))
        assertEquals(Verdict.RESTART, watchdog.check(at(220)))
    }

    @Test
    fun threeRestartsInTenMinutesThenTheErrorIsReportedOnce() {
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(2))))
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(4))))
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(6))))

        assertEquals(Verdict.GIVE_UP, watchdog.check(at(minutes(8))))
        assertEquals(Verdict.FAILED, watchdog.check(at(minutes(9))))
        assertEquals(Verdict.FAILED, watchdog.check(at(minutes(11) + 59)))
    }

    @Test
    fun aRestartIsAllowedAgainOnceTheOldestLeavesTheWindow() {
        listOf(2L, 4L, 6L).forEach { assertEquals(Verdict.RESTART, watchdog.check(at(minutes(it)))) }
        assertEquals(Verdict.GIVE_UP, watchdog.check(at(minutes(8))))

        // The restart at minute 2 is 10 minutes old at minute 12, the one at 4 at minute 14, and so on.
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(12))))
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(14))))
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(16))))
        // Still no data: 12, 14 and 16 fill the window again and the failure is reported again.
        assertEquals(Verdict.GIVE_UP, watchdog.check(at(minutes(18))))
        assertEquals(Verdict.FAILED, watchdog.check(at(minutes(20))))
    }

    @Test
    fun dataAfterGivingUpClearsTheError() {
        listOf(2L, 4L, 6L).forEach { watchdog.check(at(minutes(it))) }
        assertEquals(Verdict.GIVE_UP, watchdog.check(at(minutes(8))))

        watchdog.onData(at(minutes(9)))

        assertEquals(Verdict.OK, watchdog.check(at(minutes(10))))
        // Restarts are still counted per window: the one of minute 2 leaves it at minute 12.
        assertEquals(Verdict.GIVE_UP, watchdog.check(at(minutes(11))))
        assertEquals(Verdict.RESTART, watchdog.check(at(minutes(12) + 1)))
    }

    @Test
    fun notStartedMeansNothingToWatch() {
        assertEquals(Verdict.OK, TrackerWatchdog().check(at(minutes(60))))
    }
}
