package pl.thelpy.core.data.repository

import app.cash.turbine.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchStatus
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant

/** W-004: watch status from the connection, the last stored batch and the staleness threshold (test clock). */
class WatchStatusTest {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")
    private val clock = TestClock(t0)
    private val watch = WatchConnection.Connected("Galaxy Watch8")

    @Test
    fun thresholdIsAtLeastThreeSendIntervals() {
        assertEquals(Duration.ofMinutes(5), WatchStaleness.SEND_INTERVAL)
        assertEquals(Duration.ofMinutes(15), WatchStaleness.STALE_AFTER)
        assertTrue(WatchStaleness.STALE_AFTER >= WatchStaleness.SEND_INTERVAL.multipliedBy(3))
    }

    @Test
    fun disconnectedWins() {
        assertEquals(WatchStatus.Disconnected, watchStatus(WatchConnection.Disconnected, null, t0))
        assertEquals(WatchStatus.Disconnected, watchStatus(WatchConnection.Disconnected, t0.minusSeconds(7_200), t0))
    }

    @Test
    fun connectedWithoutAnyBatchIsNotStale() {
        assertEquals(WatchStatus.Connected("Galaxy Watch8", null), watchStatus(watch, null, t0))
    }

    @Test
    fun staleOnlyAfterMoreThanFifteenMinutesWithoutABatch() {
        val last = t0

        // Normal gaps between 5-minute bundles, two missed bundles and exactly the threshold: still connected.
        listOf(0L, 5L, 10L, 15L).forEach { minutes ->
            assertEquals(
                "$minutes min",
                WatchStatus.Connected("Galaxy Watch8", last),
                watchStatus(watch, last, last.plus(Duration.ofMinutes(minutes))),
            )
        }
        assertEquals(
            WatchStatus.Stale("Galaxy Watch8", last),
            watchStatus(watch, last, last.plus(Duration.ofMinutes(15)).plusSeconds(1)),
        )
        assertEquals(
            WatchStatus.Stale("Galaxy Watch8", last),
            watchStatus(watch, last, last.plus(Duration.ofHours(3))),
        )
    }

    @Test
    fun aBatchFromTheFutureClockIsNotStale() {
        // The receipt time is the phone clock; if the clock was turned back, the watch is still not flagged.
        assertEquals(WatchStatus.Connected("Galaxy Watch8", t0), watchStatus(watch, t0, t0.minusSeconds(600)))
    }

    @Test
    fun statusTurnsStaleByItselfOnceTheThresholdPasses() =
        runTest {
            val connection = MutableStateFlow<WatchConnection>(watch)
            val lastBatchAt = MutableStateFlow<Instant?>(t0)

            watchStatusFlow(connection, lastBatchAt, clock).test {
                assertEquals(WatchStatus.Connected("Galaxy Watch8", t0), awaitItem())

                advance(Duration.ofMinutes(15))
                expectNoEvents()

                advance(Duration.ofSeconds(1))
                assertEquals(WatchStatus.Stale("Galaxy Watch8", t0), awaitItem())

                // A new bundle arrives: fresh again.
                val next = clock.instant()
                lastBatchAt.value = next
                assertEquals(WatchStatus.Connected("Galaxy Watch8", next), awaitItem())

                connection.value = WatchConnection.Disconnected
                assertEquals(WatchStatus.Disconnected, awaitItem())
                advance(Duration.ofHours(1))
                expectNoEvents()
            }
        }

    @Test
    fun bundlesEveryFiveMinutesNeverLookStale() =
        runTest {
            val lastBatchAt = MutableStateFlow<Instant?>(t0)

            watchStatusFlow(MutableStateFlow(watch), lastBatchAt, clock).test {
                assertEquals(WatchStatus.Connected("Galaxy Watch8", t0), awaitItem())
                repeat(12) {
                    advance(WatchStaleness.SEND_INTERVAL)
                    lastBatchAt.value = clock.instant()
                    assertEquals(WatchStatus.Connected("Galaxy Watch8", clock.instant()), awaitItem())
                }
            }
        }

    /** Moves the test clock and the virtual coroutine time together. */
    private fun TestScope.advance(duration: Duration) {
        clock.advanceBy(duration)
        advanceTimeBy(duration.toMillis())
        runCurrent()
    }
}
