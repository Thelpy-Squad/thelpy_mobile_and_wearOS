package pl.thelpy.wear.link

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
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.model.ThelpyWireJson
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.outbox.OutboxTestRule
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** W-007 acceptance (fake sender + test clock): bundled sends, acks, resends, no phone, moment marks, debug interval. */
@RunWith(AndroidJUnit4::class)
internal class PhoneLinkTest {
    @get:Rule
    val db = OutboxTestRule()

    private val t0: Instant get() = db.clock.instant()

    @Test
    fun nothingIsSentBeforeFiveMinutesThenFiveBatchesGoTogether() =
        runTest {
            val watch = harness()
            val start = t0

            watch.collectUntil(start.plus(Duration.ofMinutes(4)).plusSeconds(50))
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            assertEquals(4, watch.outbox.pendingBatches().size)

            watch.collectUntil(start.plus(Duration.ofMinutes(5)))

            assertEquals(FlushResult.Sent(marks = 0, batches = 5), watch.results.last())
            assertEquals(
                (1..5).map { start.plus(Duration.ofMinutes(it.toLong())) },
                watch.sender.batches().map { it.sentAt },
            )
            assertTrue(
                watch.sender.sent.all {
                    it.nodeId == FakeMessageSender.PHONE &&
                        it.path == WatchPaths.SENSOR_BATCH
                },
            )
            assertEquals(List(5) { 1 }, watch.outbox.pendingBatches().map { it.attempts })
            assertEquals(start.plus(Duration.ofMinutes(5)), watch.link.lastSentAt.first())
        }

    @Test
    fun ackedBundlesKeepTheFiveMinuteRhythm() =
        runTest {
            val watch = harness()
            val start = t0

            watch.collectUntil(start.plus(Duration.ofMinutes(5)))
            watch.sender.batches().forEach { watch.acks.onMessage(WatchPaths.ACK, ack(it.batchId)) }
            watch.collectUntil(start.plus(Duration.ofMinutes(9)).plusSeconds(50))
            assertEquals(5, watch.sender.sent.size)

            watch.collectUntil(start.plus(Duration.ofMinutes(10)))

            assertEquals(10, watch.sender.sent.size)
            assertEquals(
                (6..10).map {
                    start.plus(Duration.ofMinutes(it.toLong()))
                },
                watch.sender
                    .batches()
                    .drop(5)
                    .map { it.sentAt },
            )
        }

    @Test
    fun anAckDeletesOnlyItsBatchAndUnackedBatchesAreResentOnTheNextFlush() =
        runTest {
            val watch = harness()
            val start = t0
            watch.collectUntil(start.plus(Duration.ofMinutes(5)))
            val first = watch.sender.batches().map { it.batchId }

            assertTrue(watch.acks.onMessage(WatchPaths.ACK, ack(first[2])))
            assertFalse(watch.acks.onMessage(WatchPaths.ACK, ack(first[2])))
            assertFalse(watch.acks.onMessage(WatchPaths.MOMENT_MARK, ack(first[0])))
            assertFalse(watch.acks.onMessage(WatchPaths.ACK, "garbage".encodeToByteArray()))
            assertEquals(first - first[2], watch.outbox.pendingBatches().map { UUID.fromString(it.batchId) })

            // No resend before the next interval, then the unacked four go again with the five new ones, oldest first.
            watch.collectUntil(start.plus(Duration.ofMinutes(9)).plusSeconds(50))
            assertEquals(5, watch.sender.sent.size)
            watch.collectUntil(start.plus(Duration.ofMinutes(10)))

            val second = watch.sender.batches().drop(5)
            assertEquals(first - first[2], second.take(4).map { it.batchId })
            assertEquals((6..10).map { start.plus(Duration.ofMinutes(it.toLong())) }, second.drop(4).map { it.sentAt })
            assertEquals(listOf(2, 2, 2, 2, 1, 1, 1, 1, 1), watch.outbox.pendingBatches().map { it.attempts })
        }

    @Test
    fun withoutANearbyPhoneNothingIsSentAndNothingIsLost() =
        runTest {
            val watch = harness()
            val start = t0
            watch.sender.nearbyNode = null

            watch.collectUntil(start.plus(Duration.ofMinutes(7)))

            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            assertTrue(watch.results.drop(4).all { it == FlushResult.NoPhone })
            assertEquals(7, watch.outbox.pendingBatches().size)
            assertTrue(watch.outbox.pendingBatches().all { it.attempts == 0 })
            assertNull(watch.link.lastSentAt.first())

            watch.sender.nearbyNode = FakeMessageSender.PHONE
            watch.collectUntil(start.plus(Duration.ofMinutes(8)))

            assertEquals(
                (1..8).map { start.plus(Duration.ofMinutes(it.toLong())) },
                watch.sender.batches().map { it.sentAt },
            )
        }

    @Test
    fun aRefusedMessageStopsTheFlushAndKeepsEverything() =
        runTest {
            val watch = harness()
            watch.sender.acceptOnly = 2

            watch.collectUntil(t0.plus(Duration.ofMinutes(5)))

            assertEquals(FlushResult.Interrupted(marks = 0, batches = 2), watch.results.last())
            assertEquals(5, watch.outbox.pendingBatches().size)
            assertEquals(listOf(1, 1, 1, 0, 0), watch.outbox.pendingBatches().map { it.attempts })
        }

    @Test
    fun aMomentMarkIsSentImmediatelyAndTakesThePendingBatches() =
        runTest {
            val watch = harness()
            val start = t0
            watch.collectUntil(start.plus(Duration.ofMinutes(2)).plusSeconds(30))
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)

            val result = watch.link.markMoment()

            assertTrue(result.sent)
            assertEquals(UUID(0, 3), result.mark.id)
            assertEquals(start.plus(Duration.ofMinutes(2)).plusSeconds(30), result.mark.ts)
            assertEquals(
                WatchPaths.MOMENT_MARK,
                watch.sender.sent
                    .first()
                    .path,
            )
            assertEquals(
                WireMessages.encodeMark(result.mark),
                watch.sender.sent
                    .first()
                    .payload,
            )
            assertEquals(listOf(result.mark), watch.sender.marks())
            assertEquals(2, watch.sender.batches().size)
            assertTrue(watch.outbox.pendingMarks().isEmpty())
        }

    @Test
    fun aMarkWithoutAPhoneIsQueuedAndSentFirstOnTheNextFlush() =
        runTest {
            val watch = harness()
            watch.sender.nearbyNode = null
            watch.collectUntil(t0.plus(Duration.ofMinutes(1)))

            val result = watch.link.markMoment()

            assertFalse(result.sent)
            assertEquals(listOf("${result.mark.id}"), watch.outbox.pendingMarks().map { it.id })
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)

            watch.sender.nearbyNode = FakeMessageSender.PHONE
            assertEquals(FlushResult.Sent(marks = 1, batches = 1), watch.link.maybeFlush())
            assertEquals(
                WatchPaths.MOMENT_MARK,
                watch.sender.sent
                    .first()
                    .path,
            )
            assertEquals(listOf(result.mark), watch.sender.marks())
            assertTrue(watch.outbox.pendingMarks().isEmpty())
        }

    @Test
    fun anOpenedScreenFlushesAtOnce() =
        runTest {
            val watch = harness()
            watch.collectUntil(t0.plus(Duration.ofMinutes(2)))

            assertEquals(FlushResult.NotDue, watch.link.maybeFlush())
            assertEquals(FlushResult.Sent(marks = 0, batches = 2), watch.link.maybeFlush(FlushTrigger.SCREEN_OPENED))
        }

    @Test
    fun aOneMinuteIntervalFlushesEveryMinute() =
        runTest {
            val watch = harness(interval = Duration.ofMinutes(1))
            val start = t0

            watch.collectUntil(start.plus(Duration.ofMinutes(3)))

            assertEquals(
                listOf(FlushResult.Sent(0, 1), FlushResult.Sent(0, 2), FlushResult.Sent(0, 3)),
                watch.results,
            )
        }

    private fun harness(interval: Duration = Duration.ofMinutes(5)) =
        WatchHarness(db.clock, db.outbox, SendIntervalSource { interval })

    private fun ack(batchId: UUID): ByteArray =
        ThelpyWireJson.encodeToString(SensorBatchAck.serializer(), SensorBatchAck(batchId)).encodeToByteArray()
}
