package pl.thelpy.wear.moment

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

/**
 * W-008 acceptance: the "Oznacz moment" event build and send path (fake sender, test clock, in-memory outbox on the
 * test scheduler). The haptic confirms as soon as the mark is stored (W-014 review); sending follows in the app scope.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
internal class MarkMomentTest {
    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val db = OutboxTestRule(queryContext = dispatcher)

    private fun TestScope.harness() = WatchHarness(db.clock, db.outbox, db.rawOutbox, backgroundScope)

    @Test
    fun theHapticConfirmsAtOnceThenTheMarkGoesFirstAndTakesThePendingBatches() =
        runTest(dispatcher) {
            val watch = harness()
            val start = db.clock.instant()
            watch.collectUntil(start.plus(Duration.ofMinutes(2)).plusSeconds(20))
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            val sentAtHaptic = mutableListOf<String>()
            val haptics = FakeHaptics { sentAtHaptic += watch.sender.sent.map { it.path } }

            val mark = DefaultMarkMoment(watch.link, haptics)()

            val markedAt = start.plus(Duration.ofMinutes(2)).plusSeconds(20)
            assertEquals(MomentMarkEvent(id = UUID(0, 3), ts = markedAt), mark)
            // Confirmed before anything was sent: the mark is stored, sending must not delay the confirmation.
            assertEquals(1, haptics.confirmations)
            assertEquals(emptyList<String>(), sentAtHaptic)
            assertEquals(listOf("${mark.id}"), watch.outbox.pendingMarks().map { it.id })

            runCurrent()

            val order = listOf(WatchPaths.MOMENT_MARK, WatchPaths.SENSOR_BATCH, WatchPaths.SENSOR_BATCH)
            assertEquals(order, watch.sender.sent.map { it.path })
            assertTrue(watch.sender.sent.all { it.nodeId == FakeMessageSender.PHONE })
            assertEquals(listOf(mark), watch.sender.marks())
            assertTrue(watch.outbox.pendingMarks().isEmpty())
            // Batches stay until the phone acks them.
            assertEquals(2, watch.outbox.pendingBatches().size)
        }

    @Test
    fun withoutAPhoneTheMarkIsQueuedAndStillConfirmed() =
        runTest(dispatcher) {
            val watch = harness()
            watch.collectUntil(db.clock.instant().plusSeconds(90))
            watch.sender.nearbyNode = null
            val haptics = FakeHaptics()

            val mark = DefaultMarkMoment(watch.link, haptics)()
            runCurrent()

            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            assertEquals(listOf("${mark.id}"), watch.outbox.pendingMarks().map { it.id })
            assertEquals(1, watch.outbox.pendingBatches().size)
            assertEquals(1, haptics.confirmations)

            // The phone comes back: the queued mark goes first on the next flush, then the batch.
            watch.sender.nearbyNode = FakeMessageSender.PHONE
            watch.link.flush()
            assertEquals(listOf(mark), watch.sender.marks())
            assertEquals(listOf(WatchPaths.MOMENT_MARK, WatchPaths.SENSOR_BATCH), watch.sender.sent.map { it.path })
        }

    @Test
    fun everyTapIsItsOwnMark() =
        runTest(dispatcher) {
            val watch = harness()
            val haptics = FakeHaptics()
            val markMoment = DefaultMarkMoment(watch.link, haptics)

            val first = markMoment()
            runCurrent()
            db.clock.advanceBy(Duration.ofSeconds(20))
            val second = markMoment()
            runCurrent()

            assertEquals(listOf(first, second), watch.sender.marks())
            assertEquals(Duration.ofSeconds(20), Duration.between(first.ts, second.ts))
            assertNotEquals(first.id, second.id)
            assertEquals(2, haptics.confirmations)
        }
}
