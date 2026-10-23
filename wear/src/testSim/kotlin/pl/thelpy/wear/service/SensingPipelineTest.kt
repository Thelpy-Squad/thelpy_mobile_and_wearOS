package pl.thelpy.wear.service

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.ThelpyWireJson
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.batch.FixedDeviceId
import pl.thelpy.wear.batch.SequentialIds
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.LastSentStore
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.link.SendIntervalSource
import pl.thelpy.wear.link.SentMessage
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.outbox.OutboxDatabase
import pl.thelpy.wear.outbox.batchEndingAt
import pl.thelpy.wear.sensing.SimTrackers
import pl.thelpy.wear.ui.InMemoryPreferences
import java.time.Duration

/**
 * W-009 acceptance: readings → buffer → batch → outbox wiring, with [SimTrackers] on a test clock (virtual time) and
 * the W-007 send policy: one batch per minute in the outbox, the first five sent together at the 5-minute mark, the
 * open window stored when the collection stops; the same seed gives the same messages.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
internal class SensingPipelineTest {
    private class Run(
        val sent: List<SentMessage>,
        val stored: List<SensorBatch>,
        val storedAfterStop: List<SensorBatch>,
    )

    /**
     * Collects for [duration] of virtual time (test clock in step), then stops the collection. [backlog] batches from
     * two hours earlier wait in the outbox at the start; every send takes [sendDelay].
     */
    private fun TestScope.collect(
        duration: Duration,
        backlog: Int = 0,
        sendDelay: Duration = Duration.ZERO,
    ): Run {
        val clock = TestClock()
        val database =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OutboxDatabase::class.java)
                .setQueryCoroutineContext(StandardTestDispatcher(testScheduler))
                .allowMainThreadQueries()
                .build()
        try {
            val outbox = BatchOutbox(database.outboxDao(), clock)
            val ids = SequentialIds()
            val sender = FakeMessageSender().also { it.sendDelay = sendDelay }
            val earlier = clock.instant().minus(Duration.ofHours(2))
            backgroundScope.launch {
                repeat(backlog) { outbox.enqueue(batchEndingAt(earlier.plusSeconds(60L * (it + 1)), id = 1_000L + it)) }
            }
            runCurrent()
            val pipeline =
                SensingPipeline(
                    trackers = SimTrackers(clock, seed = SimTrackers.DEFAULT_SEED),
                    builder = BatchBuilder(clock, FixedDeviceId(DEVICE_ID), ids),
                    outbox = outbox,
                    link =
                        PhoneLink(
                            outbox,
                            sender,
                            clock,
                            SendIntervalSource { Duration.ofMinutes(5) },
                            ids,
                            LastSentStore(InMemoryPreferences()),
                            backgroundScope,
                        ),
                    interval = SendIntervalSource { Duration.ofMinutes(5) },
                    counter = {},
                )
            val job = backgroundScope.launch { pipeline.run() }
            runCurrent()
            repeat(duration.seconds.toInt()) {
                clock.advanceBy(Duration.ofSeconds(1))
                advanceTimeBy(1_000)
                runCurrent()
            }
            val stored = decode(outbox)
            job.cancel()
            runCurrent()
            return Run(sender.sent.toList(), stored, decode(outbox))
        } finally {
            database.close()
        }
    }

    private fun TestScope.decode(outbox: BatchOutbox): List<SensorBatch> {
        var batches: List<SensorBatch> = emptyList()
        backgroundScope.launch {
            batches =
                outbox.pendingBatches().map { ThelpyWireJson.decodeFromString(SensorBatch.serializer(), it.json) }
        }
        runCurrent()
        return batches
    }

    @Test
    fun oneBatchPerMinuteGoesToTheOutboxAndFiveAreSentTogether() =
        runTest {
            val start = TestClock().instant()

            val run = collect(Duration.ofMinutes(5).plusSeconds(30))

            val minutes = (1..5).map { start.plus(Duration.ofMinutes(it.toLong())) }
            assertEquals(minutes, run.stored.map { it.sentAt })
            // Sent together at the 5-minute mark; they stay in the outbox until the phone acks them.
            assertEquals(5, run.sent.size)
            assertEquals(run.stored, FakeMessageSender().also { it.sent += run.sent }.batches())
            run.stored.forEach { batch ->
                assertEquals(DEVICE_ID, batch.deviceId)
                assertTrue("ibi ${batch.ibi.size}", batch.ibi.size in 65..85)
                assertTrue("eda ${batch.eda.size}", batch.eda.size in 59..61)
                assertTrue("motion ${batch.motion.size}", batch.motion.size in 59..61)
                assertTrue(batch.ibi.all { it.ms in 600..1000 && it.status == 0 })
                // Seated at the start of the sim day: the phone sees motion below its 0.5 threshold.
                assertTrue(batch.motion.all { it.variance < 0.05f })
            }
        }

    @Test
    fun stoppingStoresTheOpenWindowEarly() =
        runTest {
            val start = TestClock().instant()

            val run = collect(Duration.ofMinutes(2).plusSeconds(30))

            assertEquals(2, run.stored.size)
            val partial = run.storedAfterStop.last()
            assertEquals(3, run.storedAfterStop.size)
            assertEquals(start.plus(Duration.ofMinutes(2)).plusSeconds(30), partial.sentAt)
            assertTrue(partial.ibi.isNotEmpty() && partial.eda.isNotEmpty() && partial.motion.isNotEmpty())
            assertTrue(partial.ibi.all { it.ts < partial.sentAt })
        }

    @Test
    fun everyFiveMinutesThePendingBatchesGoAgain() =
        runTest {
            val run = collect(Duration.ofMinutes(10).plusSeconds(1))

            assertEquals(10, run.stored.size)
            // Nothing was acked: at minute 10 the first five go again with the next five (phone ingest is idempotent).
            assertEquals(15, run.sent.size)
            val second = FakeMessageSender().also { it.sent += run.sent.drop(5) }.batches()
            assertEquals(run.stored, second)
        }

    @Test
    fun collectionKeepsBuildingBatchesWhileABacklogFlushRuns() =
        runTest {
            val start = TestClock().instant()

            // 30 old batches at 10 s per message: the flush started at minute 1 is still running at 3:30.
            val run = collect(Duration.ofMinutes(3).plusSeconds(30), backlog = 30, sendDelay = Duration.ofSeconds(10))

            assertTrue("sent ${run.sent.size}", run.sent.size in 10..25)
            val minutes = (1..3).map { start.plus(Duration.ofMinutes(it.toLong())) }
            assertEquals(minutes, run.stored.map { it.sentAt }.filter { !it.isBefore(start) })
            assertEquals(33, run.stored.size)
        }

    @Test
    fun theSameSeedGivesTheSameMessages() =
        runTest {
            val first = collect(Duration.ofMinutes(5).plusSeconds(1))
            val second = collect(Duration.ofMinutes(5).plusSeconds(1))

            assertEquals(first.sent, second.sent)
        }

    private companion object {
        const val DEVICE_ID = "a7e3f1c2-58d4-4b9e-8f26-0d1c3e5b7a90"
    }
}
