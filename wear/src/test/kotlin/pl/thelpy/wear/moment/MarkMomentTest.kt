package pl.thelpy.wear.moment

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.SentMessage
import pl.thelpy.wear.link.WatchHarness
import pl.thelpy.wear.outbox.OutboxTestRule
import java.time.Duration
import java.util.UUID

/** W-008 acceptance: the "Oznacz moment" event build and send path (fake sender, test clock, in-memory outbox). */
@RunWith(AndroidJUnit4::class)
internal class MarkMomentTest {
    @get:Rule
    val db = OutboxTestRule()

    @Test
    fun withAPhoneNearbyTheMarkGoesFirstThenThePendingBatchesThenTheHaptic() =
        runTest {
            val watch = WatchHarness(db.clock, db.outbox)
            val start = db.clock.instant()
            watch.collectUntil(start.plus(Duration.ofMinutes(2)).plusSeconds(20))
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            val sentAtHaptic = mutableListOf<String>()
            val haptics = FakeHaptics { sentAtHaptic += watch.sender.sent.map { it.path } }

            val result = DefaultMarkMoment(watch.link, haptics)()

            val markedAt = start.plus(Duration.ofMinutes(2)).plusSeconds(20)
            assertEquals(MomentMarkEvent(id = UUID(0, 3), ts = markedAt), result.mark)
            assertTrue(result.sent)
            val order = listOf(WatchPaths.MOMENT_MARK, WatchPaths.SENSOR_BATCH, WatchPaths.SENSOR_BATCH)
            assertEquals(order, watch.sender.sent.map { it.path })
            assertTrue(watch.sender.sent.all { it.nodeId == FakeMessageSender.PHONE })
            assertEquals(listOf(result.mark), watch.sender.marks())
            assertTrue(watch.outbox.pendingMarks().isEmpty())
            // Batches stay until the phone acks them; the haptic comes after the send.
            assertEquals(2, watch.outbox.pendingBatches().size)
            assertEquals(1, haptics.confirmations)
            assertEquals(order, sentAtHaptic)
        }

    @Test
    fun withoutAPhoneTheMarkIsQueuedAndStillConfirmed() =
        runTest {
            val watch = WatchHarness(db.clock, db.outbox)
            watch.collectUntil(db.clock.instant().plusSeconds(90))
            watch.sender.nearbyNode = null
            val haptics = FakeHaptics()

            val result = DefaultMarkMoment(watch.link, haptics)()

            assertFalse(result.sent)
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            assertEquals(listOf("${result.mark.id}"), watch.outbox.pendingMarks().map { it.id })
            assertEquals(1, watch.outbox.pendingBatches().size)
            assertEquals(1, haptics.confirmations)

            // The phone comes back: the queued mark goes first on the next flush, then the batch.
            watch.sender.nearbyNode = FakeMessageSender.PHONE
            watch.link.flush()
            assertEquals(listOf(result.mark), watch.sender.marks())
            assertEquals(listOf(WatchPaths.MOMENT_MARK, WatchPaths.SENSOR_BATCH), watch.sender.sent.map { it.path })
        }

    @Test
    fun everyTapIsItsOwnMark() =
        runTest {
            val watch = WatchHarness(db.clock, db.outbox)
            val haptics = FakeHaptics()
            val markMoment = DefaultMarkMoment(watch.link, haptics)

            val first = markMoment()
            db.clock.advanceBy(Duration.ofSeconds(20))
            val second = markMoment()

            assertEquals(listOf(first.mark, second.mark), watch.sender.marks())
            assertEquals(Duration.ofSeconds(20), Duration.between(first.mark.ts, second.mark.ts))
            assertNotEquals(first.mark.id, second.mark.id)
            assertEquals(2, haptics.confirmations)
        }
}
