package pl.thelpy.wear.outbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.wear.link.WireMessages
import java.time.Duration
import java.util.UUID

/** W-006 / brief §4: Room outbox — insert, delete on ack, 24 h retention with a dropped counter, mark queue. */
@RunWith(AndroidJUnit4::class)
internal class BatchOutboxTest {
    @get:Rule
    val db = OutboxTestRule()

    private val clock get() = db.clock
    private val outbox get() = db.outbox

    @Test
    fun storesTheEncodedBatchWithItsTimes() =
        runTest {
            val batch = batchEndingAt(clock.instant(), id = 1)
            clock.advanceBy(Duration.ofSeconds(2))

            outbox.enqueue(batch)

            val stored = outbox.pendingBatches().single()
            assertEquals(batch.batchId.toString(), stored.batchId)
            assertEquals(WireMessages.encodeBatch(batch), stored.json)
            assertEquals(batch.sentAt.minusSeconds(60), stored.windowStart)
            assertEquals(clock.instant(), stored.createdAt)
            assertEquals(0, stored.attempts)
            assertNull(stored.lastAttemptAt)
            assertEquals(batch.sentAt.minusSeconds(60), outbox.oldestWindowStart())
        }

    @Test
    fun pendingBatchesComeOldestFirstAndAreStoredOnce() =
        runTest {
            val t = clock.instant()
            outbox.enqueue(batchEndingAt(t.plusSeconds(120), id = 3))
            outbox.enqueue(batchEndingAt(t.plusSeconds(60), id = 2))
            outbox.enqueue(batchEndingAt(t, id = 1))
            outbox.enqueue(batchEndingAt(t, id = 1))

            assertEquals(
                listOf(UUID(0, 1), UUID(0, 2), UUID(0, 3)).map { "$it" },
                outbox.pendingBatches().map { it.batchId },
            )
        }

    @Test
    fun attemptsAreCounted() =
        runTest {
            val batch = batchEndingAt(clock.instant(), id = 1)
            outbox.enqueue(batch)

            outbox.recordAttempt(batch.batchId.toString())
            clock.advanceBy(Duration.ofMinutes(5))
            outbox.recordAttempt(batch.batchId.toString())

            val stored = outbox.pendingBatches().single()
            assertEquals(2, stored.attempts)
            assertEquals(clock.instant(), stored.lastAttemptAt)
        }

    @Test
    fun anAckDeletesOnlyItsBatch() =
        runTest {
            val t = clock.instant()
            (1L..3L).forEach { outbox.enqueue(batchEndingAt(t.plusSeconds(60 * it), id = it)) }

            assertTrue(outbox.acknowledge(UUID(0, 2)))
            assertFalse(outbox.acknowledge(UUID(0, 2)))
            assertFalse(outbox.acknowledge(UUID(0, 99)))

            assertEquals(listOf("${UUID(0, 1)}", "${UUID(0, 3)}"), outbox.pendingBatches().map { it.batchId })
            assertEquals(0L, outbox.observeStatus().first().droppedBatches)
        }

    @Test
    fun batchesOlderThan24HoursAreDroppedAndCounted() =
        runTest {
            outbox.enqueue(batchEndingAt(clock.instant(), id = 1))
            clock.advanceBy(Duration.ofHours(1))
            outbox.enqueue(batchEndingAt(clock.instant(), id = 2))

            // Exactly 24 h old: still kept.
            clock.advanceBy(Duration.ofHours(23))
            assertEquals(2, outbox.pendingBatches().size)

            clock.advanceBy(Duration.ofMillis(1))
            assertEquals(listOf("${UUID(0, 2)}"), outbox.pendingBatches().map { it.batchId })

            clock.advanceBy(Duration.ofHours(2))
            val pruned = outbox.prune()
            assertEquals(Pruned(batches = 1, marks = 0), pruned)
            assertEquals(
                OutboxStatus(pendingBatches = 0, pendingMarks = 0, droppedBatches = 2, droppedMarks = 0),
                outbox.observeStatus().first(),
            )
            assertNull(outbox.oldestWindowStart())
        }

    @Test
    fun marksQueueInOrderAndLeaveWhenSent() =
        runTest {
            val first = MomentMarkEvent(UUID(1, 1), clock.instant())
            outbox.enqueueMark(first)
            clock.advanceBy(Duration.ofMinutes(3))
            val second = MomentMarkEvent(UUID(1, 2), clock.instant())
            outbox.enqueueMark(second)
            outbox.enqueueMark(second)

            val queued = outbox.pendingMarks()
            assertEquals(listOf("${first.id}", "${second.id}"), queued.map { it.id })
            assertEquals(WireMessages.encodeMark(first), queued.first().json)
            assertEquals(2, outbox.observeStatus().first().pendingMarks)

            outbox.removeMark("${first.id}")
            assertEquals(listOf("${second.id}"), outbox.pendingMarks().map { it.id })
        }

    @Test
    fun marksOlderThan24HoursAreDroppedToo() =
        runTest {
            outbox.enqueueMark(MomentMarkEvent(UUID(1, 1), clock.instant()))
            clock.advanceBy(Duration.ofHours(25))

            assertEquals(emptyList<PendingMark>(), outbox.pendingMarks())
            assertEquals(1L, outbox.observeStatus().first().droppedMarks)
        }

    @Test
    fun clearEmptiesEverything() =
        runTest {
            outbox.enqueue(batchEndingAt(clock.instant(), id = 1))
            outbox.enqueueMark(MomentMarkEvent(UUID(1, 1), clock.instant()))
            clock.advanceBy(Duration.ofHours(25))
            outbox.enqueue(batchEndingAt(clock.instant(), id = 2))

            outbox.clear()

            assertEquals(OutboxStatus(0, 0, 0, 0), outbox.observeStatus().first())
        }
}
