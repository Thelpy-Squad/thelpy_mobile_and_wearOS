package pl.thelpy.wear.link

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.RawFileAck
import pl.thelpy.core.model.SensorBatchAck
import pl.thelpy.core.model.ThelpyWireJson
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.moment.DefaultMarkMoment
import pl.thelpy.wear.moment.FakeHaptics
import pl.thelpy.wear.outbox.OutboxTestRule
import pl.thelpy.wear.outbox.RawFile
import pl.thelpy.wear.outbox.batchEndingAt
import pl.thelpy.wear.outbox.rawFileIn
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * W-007 acceptance (fake sender + test clock): bundled sends, acks, resends, no phone, moment marks, debug interval;
 * W-014 review: marks never wait behind a backlog, no resend of batches sent within the interval, the phone's return
 * sends what waits, a delete stops a running flush. Room runs on the test scheduler, so the link's app-scope work
 * (marks, requested flushes) is covered by `runCurrent` and virtual time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
internal class PhoneLinkTest {
    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val db = OutboxTestRule(queryContext = dispatcher)

    private val t0: Instant get() = db.clock.instant()

    @Test
    fun nothingIsSentBeforeFiveMinutesThenFiveBatchesGoTogether() =
        runTest(dispatcher) {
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
        runTest(dispatcher) {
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
        runTest(dispatcher) {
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
        runTest(dispatcher) {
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
        runTest(dispatcher) {
            val watch = harness()
            watch.sender.acceptOnly = 2

            watch.collectUntil(t0.plus(Duration.ofMinutes(5)))

            assertEquals(FlushResult.Interrupted(marks = 0, batches = 2), watch.results.last())
            assertEquals(5, watch.outbox.pendingBatches().size)
            assertEquals(listOf(1, 1, 1, 0, 0), watch.outbox.pendingBatches().map { it.attempts })
        }

    @Test
    fun aMomentMarkIsSentImmediatelyAndTakesThePendingBatches() =
        runTest(dispatcher) {
            val watch = harness()
            val start = t0
            watch.collectUntil(start.plus(Duration.ofMinutes(2)).plusSeconds(30))
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)

            val mark = watch.link.markMoment()
            runCurrent()

            assertEquals(UUID(0, 3), mark.id)
            assertEquals(start.plus(Duration.ofMinutes(2)).plusSeconds(30), mark.ts)
            assertEquals(
                WatchPaths.MOMENT_MARK,
                watch.sender.sent
                    .first()
                    .path,
            )
            assertEquals(
                WireMessages.encodeMark(mark),
                watch.sender.sent
                    .first()
                    .payload,
            )
            assertEquals(listOf(mark), watch.sender.marks())
            assertEquals(2, watch.sender.batches().size)
            assertTrue(watch.outbox.pendingMarks().isEmpty())
        }

    @Test
    fun aMarkWithoutAPhoneIsQueuedAndSentFirstOnTheNextFlush() =
        runTest(dispatcher) {
            val watch = harness()
            watch.sender.nearbyNode = null
            watch.collectUntil(t0.plus(Duration.ofMinutes(1)))

            val mark = watch.link.markMoment()
            runCurrent()

            assertEquals(listOf("${mark.id}"), watch.outbox.pendingMarks().map { it.id })
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)

            watch.sender.nearbyNode = FakeMessageSender.PHONE
            assertEquals(FlushResult.Sent(marks = 1, batches = 1), watch.link.maybeFlush())
            assertEquals(
                WatchPaths.MOMENT_MARK,
                watch.sender.sent
                    .first()
                    .path,
            )
            assertEquals(listOf(mark), watch.sender.marks())
            assertTrue(watch.outbox.pendingMarks().isEmpty())
        }

    @Test
    fun aQueuedMarkGoesOutAsSoonAsThePhoneIsReachableAgain() =
        runTest(dispatcher) {
            val watch = harness()
            watch.sender.nearbyNode = null
            watch.collectUntil(t0.plus(Duration.ofMinutes(1)))
            val mark = watch.link.markMoment()
            runCurrent()
            assertEquals(emptyList<SentMessage>(), watch.sender.sent)
            assertEquals(1, watch.sender.reachabilityListeners.value)

            watch.sender.phoneReturns()
            runCurrent()

            // The mark goes without waiting for a screen or the next check; the batch keeps the 5-minute rhythm.
            assertEquals(listOf(mark), watch.sender.marks())
            assertEquals(listOf(WatchPaths.MOMENT_MARK), watch.sender.sent.map { it.path })
            assertTrue(watch.outbox.pendingMarks().isEmpty())
            assertEquals(0, watch.sender.reachabilityListeners.value)
        }

    @Test
    fun batchesWaitingForThePhoneGoWhenItIsReachableAgainWithOneListener() =
        runTest(dispatcher) {
            val watch = harness()
            val start = t0
            watch.sender.nearbyNode = null
            watch.collectUntil(start.plus(Duration.ofMinutes(7)))
            runCurrent()
            assertEquals(3, watch.results.count { it == FlushResult.NoPhone })
            assertEquals(1, watch.sender.reachabilityListeners.value)

            watch.sender.phoneReturns()
            runCurrent()

            assertEquals(
                (1..7).map { start.plus(Duration.ofMinutes(it.toLong())) },
                watch.sender.batches().map { it.sentAt },
            )
            assertEquals(0, watch.sender.reachabilityListeners.value)
        }

    @Test
    fun aScreenOpenOrAMarkSoonAfterAFlushSendsOnlyBatchesNotSentWithinTheInterval() =
        runTest(dispatcher) {
            val watch = harness()
            val start = t0
            watch.collectUntil(start.plus(Duration.ofMinutes(5)))
            assertEquals(5, watch.sender.sent.size)

            db.clock.advanceBy(Duration.ofSeconds(20))
            assertEquals(FlushResult.Sent(marks = 0, batches = 0), watch.link.maybeFlush(FlushTrigger.SCREEN_OPENED))
            watch.collectUntil(start.plus(Duration.ofMinutes(6)))
            assertEquals(FlushResult.Sent(marks = 0, batches = 1), watch.link.maybeFlush(FlushTrigger.SCREEN_OPENED))
            val mark = watch.link.markMoment()
            runCurrent()

            // The five in flight were not sent again, the sixth went once, the mark went on its own.
            val batchIds = watch.sender.batches().map { it.batchId }
            assertEquals(6, batchIds.size)
            assertEquals(batchIds.distinct(), batchIds)
            assertEquals(listOf(mark), watch.sender.marks())
            assertEquals(List(6) { 1 }, watch.outbox.pendingBatches().map { it.attempts })
        }

    @Test
    fun aMarkDuringABacklogFlushIsConfirmedAtOnceAndSentWithinOneSecond() =
        runTest(dispatcher) {
            val watch = harness()
            backlog(watch, count = BACKLOG)
            watch.link.requestFlush()
            advanceTimeBy(10_000)
            runCurrent()
            val sentBeforeTap = watch.sender.sent.size
            assertTrue("sent before the tap: $sentBeforeTap", sentBeforeTap in 40..60)

            val haptics = FakeHaptics()
            val tappedAt = currentTime
            val mark = DefaultMarkMoment(watch.link, haptics)()

            // Stored and confirmed without waiting for any message.
            assertEquals(1, haptics.confirmations)
            assertEquals(tappedAt, currentTime)
            advanceTimeBy(1_000)
            runCurrent()
            val markIndex = watch.sender.sent.indexOfFirst { it.path == WatchPaths.MOMENT_MARK }
            assertTrue("mark at $markIndex after $sentBeforeTap", markIndex in sentBeforeTap..sentBeforeTap + 2)

            // The flush runs in the app scope (backgroundScope), which advanceUntilIdle does not wait for.
            advanceTimeBy(BACKLOG * SLOW_SEND.toMillis() * 2)
            // Once, and the backlog still went whole (the mark's own flush resent nothing just sent).
            assertEquals(listOf(mark), watch.sender.marks())
            assertEquals(BACKLOG, watch.sender.batches().size)
        }

    @Test
    fun aCheckAfterALongFlushResendsOnlyBatchesSentAnIntervalAgo() =
        runTest(dispatcher) {
            val watch = harness()
            backlog(watch, count = 20)
            watch.sender.sendDelay = Duration.ofSeconds(40)
            // The test clock follows virtual time (1 s steps), as the batch attempts need it.
            backgroundScope.launch {
                while (true) {
                    delay(1_000)
                    db.clock.advanceBy(Duration.ofSeconds(1))
                }
            }
            watch.link.requestFlush()
            runCurrent()
            // The pipeline asks again every minute while the 800 s flush runs: one more flush after it.
            repeat(13) {
                advanceTimeBy(60_000)
                watch.link.requestFlush()
            }
            advanceTimeBy(1_000_000)

            // Attempts at 0, 40, …, 760 s; the second flush at 800 s resends those at most 500 s old: 0…480 s.
            assertEquals(List(13) { 2 } + List(7) { 1 }, watch.outbox.pendingBatches().map { it.attempts })
            assertEquals(33, watch.sender.batches().size)
        }

    @Test
    fun aDeleteStopsARunningFlushBeforeItsNextMessage() =
        runTest(dispatcher) {
            val watch = harness()
            backlog(watch, count = BACKLOG)
            watch.link.requestFlush()
            advanceTimeBy(1_000)
            val sentBefore = watch.sender.sent.size

            watch.link.reset()
            advanceTimeBy(BACKLOG * SLOW_SEND.toMillis())

            assertTrue("sent before $sentBefore", sentBefore in 3..6)
            assertTrue(watch.sender.sent.size <= sentBefore + 1)
            assertEquals(emptyList<Any>(), watch.outbox.pendingBatches())
        }

    @Test
    fun anOpenedScreenFlushesAtOnce() =
        runTest(dispatcher) {
            val watch = harness()
            watch.collectUntil(t0.plus(Duration.ofMinutes(2)))

            assertEquals(FlushResult.NotDue, watch.link.maybeFlush())
            assertEquals(FlushResult.Sent(marks = 0, batches = 2), watch.link.maybeFlush(FlushTrigger.SCREEN_OPENED))
        }

    @Test
    fun aOneMinuteIntervalFlushesEveryMinute() =
        runTest(dispatcher) {
            val watch = harness(interval = Duration.ofMinutes(1))
            val start = t0

            watch.collectUntil(start.plus(Duration.ofMinutes(3)))

            assertEquals(
                listOf(FlushResult.Sent(0, 1), FlushResult.Sent(0, 2), FlushResult.Sent(0, 3)),
                watch.results,
            )
        }

    @Test
    fun rawFilesGoAfterTheBatchesOfTheSameFlush() =
        runTest(dispatcher) {
            val watch = harness()
            watch.collectUntil(t0.plus(Duration.ofMinutes(1)))
            storeRaw(watch, id = 1, windowStart = t0)

            assertEquals(FlushResult.Sent(marks = 0, batches = 1, rawFiles = 1), watch.link.flush())

            assertEquals(listOf(WatchPaths.SENSOR_BATCH), watch.sender.sent.map { it.path })
            assertEquals(
                listOf("/thelpy/raw/${UUID(0, 1)}/${t0.toEpochMilli()}"),
                watch.sender.sentFiles.map { it.path },
            )
            assertEquals(listOf(1), watch.rawOutbox.pending().map { it.attempts })
        }

    @Test
    fun aRawFileWithoutBatchesIsSentWhenItIsDue() =
        runTest(dispatcher) {
            val watch = harness()
            storeRaw(watch, id = 2, windowStart = t0)

            assertEquals(FlushResult.NotDue, watch.link.maybeFlush())
            db.clock.advanceBy(Duration.ofMinutes(5))
            assertEquals(FlushResult.Sent(marks = 0, batches = 0, rawFiles = 1), watch.link.maybeFlush())
            assertEquals(1, watch.sender.sentFiles.size)
        }

    @Test
    fun aFlushSendsAtMostSixtyRawFilesOldestFirstAndTheRestGoesWithTheNextFlush() =
        runTest(dispatcher) {
            val watch = harness()
            repeat(61) { storeRaw(watch, id = it + 1L, windowStart = t0.plusSeconds(60L * it)) }

            assertEquals(FlushResult.Sent(marks = 0, batches = 0, rawFiles = 60), watch.link.flush())

            assertEquals(
                (0 until 60).map { "/thelpy/raw/${UUID(0, it + 1L)}/${t0.plusSeconds(60L * it).toEpochMilli()}" },
                watch.sender.sentFiles.map { it.path },
            )
            assertEquals(FlushResult.Sent(marks = 0, batches = 0, rawFiles = 1), watch.link.flush())
            assertEquals(
                "/thelpy/raw/${UUID(0, 61)}/${t0.plusSeconds(60L * 60).toEpochMilli()}",
                watch.sender.sentFiles
                    .last()
                    .path,
            )
            assertEquals(List(61) { 1 }, watch.rawOutbox.pending().map { it.attempts })
        }

    @Test
    fun aRefusedRawFileStopsTheRestAndKeepsThem() =
        runTest(dispatcher) {
            val watch = harness()
            storeRaw(watch, id = 1, windowStart = t0)
            storeRaw(watch, id = 2, windowStart = t0.plusSeconds(60))
            watch.sender.acceptOnly = 1

            assertEquals(FlushResult.Interrupted(marks = 0, batches = 0, rawFiles = 1), watch.link.flush())

            assertEquals(1, watch.sender.sentFiles.size)
            assertEquals(listOf(1, 1), watch.rawOutbox.pending().map { it.attempts })
        }

    @Test
    fun rawFilesWaitWhileABatchIsRefused() =
        runTest(dispatcher) {
            val watch = harness()
            watch.collectUntil(t0.plus(Duration.ofMinutes(1)))
            storeRaw(watch, id = 1, windowStart = t0)
            watch.sender.acceptOnly = 0

            assertEquals(FlushResult.Interrupted(marks = 0, batches = 0, rawFiles = 0), watch.link.flush())

            assertEquals(emptyList<SentFile>(), watch.sender.sentFiles)
            assertEquals(listOf(0), watch.rawOutbox.pending().map { it.attempts })
        }

    @Test
    fun aResetDeletesTheRawFilesAndTheirFiles() =
        runTest(dispatcher) {
            val watch = harness()
            val raw = storeRaw(watch, id = 1, windowStart = t0)

            watch.link.reset()

            assertEquals(emptyList<String>(), watch.rawOutbox.pending().map { it.fileId })
            assertFalse(raw.file.exists())
        }

    @Test
    fun aRawAckDeletesOnlyItsFile() =
        runTest(dispatcher) {
            val watch = harness()
            val first = storeRaw(watch, id = 1, windowStart = t0)
            val second = storeRaw(watch, id = 2, windowStart = t0.plusSeconds(60))
            watch.link.flush()

            assertTrue(watch.acks.onMessage(WatchPaths.ACK_RAW, rawAck(first.fileId)))
            assertFalse(watch.acks.onMessage(WatchPaths.ACK_RAW, rawAck(first.fileId)))
            assertFalse(watch.acks.onMessage(WatchPaths.ACK, rawAck(second.fileId)))

            assertFalse(first.file.exists())
            assertTrue(second.file.exists())
            assertEquals(listOf("${second.fileId}"), watch.rawOutbox.pending().map { it.fileId })
        }

    /** Stores a raw file for the minute at [windowStart], as the recorder hands it to the outbox. */
    private suspend fun storeRaw(
        watch: WatchHarness,
        id: Long,
        windowStart: Instant,
    ): RawFile {
        val raw = rawFileIn(db.rawFolder, UUID(0, id), windowStart)
        watch.rawOutbox.store { raw }
        return raw
    }

    private fun rawAck(fileId: UUID): ByteArray =
        ThelpyWireJson.encodeToString(RawFileAck.serializer(), RawFileAck(fileId)).encodeToByteArray()

    private fun TestScope.harness(interval: Duration = Duration.ofMinutes(5)) =
        WatchHarness(db.clock, db.outbox, db.rawOutbox, backgroundScope, SendIntervalSource { interval })

    /** [count] batches of past minutes, 13 h later (due, within the 24 h retention), with a slow phone link. */
    private suspend fun backlog(
        watch: WatchHarness,
        count: Int,
    ) {
        repeat(count) { watch.outbox.enqueue(batchEndingAt(t0.plusSeconds(60L * (it + 1)), id = 1_000L + it)) }
        db.clock.advanceBy(Duration.ofHours(13))
        watch.sender.sendDelay = SLOW_SEND
    }

    private fun ack(batchId: UUID): ByteArray =
        ThelpyWireJson.encodeToString(SensorBatchAck.serializer(), SensorBatchAck(batchId)).encodeToByteArray()

    private companion object {
        /** About 12 h of batches after a long disconnect. */
        const val BACKLOG = 720
        val SLOW_SEND: Duration = Duration.ofMillis(200)
    }
}
