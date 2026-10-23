package pl.thelpy.core.data.work

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.data.sensing.DetectionRange
import java.time.Instant

/** W-005: coalescing of the detection requests of a watch flush or backlog. */
class PendingDetectionsTest {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")
    private val pending = PendingDetections()

    private fun minutes(
        from: Long,
        until: Long,
    ) = DetectionRange(t0.plusSeconds(from * 60), t0.plusSeconds(until * 60))

    @Test
    fun theFirstRunClaimsEveryPendingRange_theOthersAreSkipped() {
        val tickets = (0L until 5L).map { pending.add(minutes(it, it + 2)) }

        val claim = checkNotNull(pending.claim(tickets[0], minutes(0, 2)))

        assertEquals(minutes(0, 6), claim.range)
        assertEquals(0, pending.size)
        tickets.drop(1).forEach { assertNull(pending.claim(it, minutes(0, 1))) }
    }

    @Test
    fun aRequestAddedAfterAClaimIsNotSkipped() {
        val first = pending.add(minutes(0, 2))
        pending.claim(first, minutes(0, 2))

        // A late batch fills an older gap after the run: it must be detected, although its range lies inside.
        val late = pending.add(minutes(1, 2))

        assertEquals(minutes(1, 2), pending.claim(late, minutes(1, 2))?.range)
    }

    @Test
    fun aFailedRunPutsItsRangesBack() {
        val tickets = (0L until 3L).map { pending.add(minutes(it, it + 2)) }
        val claim = checkNotNull(pending.claim(tickets[0], minutes(0, 2)))

        pending.release(claim)

        assertEquals(3, pending.size)
        assertEquals(minutes(0, 4), pending.claim(tickets[0], minutes(0, 2))?.range)
    }

    @Test
    fun requestsOfAnotherProcessOrWithoutTicketAlwaysRun() {
        val previousProcess = PendingDetections().add(minutes(0, 2))
        pending.add(minutes(10, 12))

        // Its own range plus whatever is pending here.
        assertEquals(minutes(0, 12), pending.claim(previousProcess, minutes(0, 2))?.range)
        assertEquals(minutes(3, 4), pending.claim(null, minutes(3, 4))?.range)
    }
}
