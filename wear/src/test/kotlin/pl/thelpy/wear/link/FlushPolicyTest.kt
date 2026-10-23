package pl.thelpy.wear.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** W-007 / brief §4: the pure send policy. */
class FlushPolicyTest {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")
    private val five = Duration.ofMinutes(5)

    @Test
    fun nothingPendingNothingToDo() {
        assertFalse(check(state(oldest = null), now = t0.plus(Duration.ofHours(3))))
    }

    @Test
    fun flushesWhenTheOldestDataReachesTheInterval() {
        val state = state(oldest = t0)

        assertFalse(check(state, now = t0.plus(five).minusMillis(1)))
        assertTrue(check(state, now = t0.plus(five)))
        assertTrue(check(state, now = t0.plus(Duration.ofHours(2))))
    }

    @Test
    fun waitsOneIntervalAfterTheLastFlushSoUnackedBatchesGoOnTheNextFlush() {
        val state = state(oldest = t0, lastFlushAt = t0.plus(five))

        assertFalse(check(state, now = t0.plus(Duration.ofMinutes(9))))
        assertTrue(check(state, now = t0.plus(Duration.ofMinutes(10))))
    }

    @Test
    fun aQueuedMarkGoesWithTheNextCheck() {
        assertTrue(check(state(oldest = null, marks = true), now = t0))
        assertFalse(check(state(oldest = null, marks = true, lastFlushAt = t0), now = t0.plusSeconds(60)))
    }

    @Test
    fun aMomentMarkOrAnOpenedScreenAlwaysFlushes() {
        val fresh = state(oldest = t0, lastFlushAt = t0)

        for (trigger in listOf(FlushTrigger.MOMENT_MARKED, FlushTrigger.SCREEN_OPENED)) {
            assertTrue(FlushPolicy.shouldFlush(trigger, fresh, now = t0, interval = five))
            assertTrue(FlushPolicy.shouldFlush(trigger, state(oldest = null), now = t0, interval = five))
        }
    }

    @Test
    fun followsTheGivenInterval() {
        val oneMinute = Duration.ofMinutes(1)

        assertTrue(FlushPolicy.shouldFlush(FlushTrigger.CHECK, state(oldest = t0), t0.plus(oneMinute), oneMinute))
        assertFalse(FlushPolicy.shouldFlush(FlushTrigger.CHECK, state(oldest = t0), t0.plus(oneMinute), five))
    }

    private fun check(
        state: FlushState,
        now: Instant,
    ) = FlushPolicy.shouldFlush(FlushTrigger.CHECK, state, now, five)

    private fun state(
        oldest: Instant?,
        marks: Boolean = false,
        lastFlushAt: Instant? = null,
    ) = FlushState(oldestPendingWindowStart = oldest, hasPendingMarks = marks, lastFlushAt = lastFlushAt)
}
