package pl.thelpy.wear.service

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.wear.batch.BatchBuilder
import pl.thelpy.wear.batch.DataStoreDeviceIdStore
import pl.thelpy.wear.batch.SequentialIds
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.LastSentStore
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.link.SendIntervalSource
import pl.thelpy.wear.outbox.OutboxStatus
import pl.thelpy.wear.outbox.OutboxTestRule
import pl.thelpy.wear.outbox.RawDirectory
import pl.thelpy.wear.outbox.batchEndingAt
import pl.thelpy.wear.outbox.rawFileIn
import pl.thelpy.wear.raw.BatteryLevelSource
import pl.thelpy.wear.raw.RawRecorder
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.ui.InMemoryPreferences
import java.time.Duration
import java.util.UUID

/**
 * W-012 acceptance: "Usuń dane z zegarka" empties the outbox (batches, marks, dropped counters) and also deletes the
 * open window, the last send time and the device id (a new one follows).
 */
@RunWith(AndroidJUnit4::class)
internal class DeleteWatchDataTest {
    @get:Rule
    val db = OutboxTestRule()

    private val clock get() = db.clock
    private val ids = SequentialIds()
    private val preferences = InMemoryPreferences()
    private val deviceIds = DataStoreDeviceIdStore(preferences, ids)
    private val lastSent = LastSentStore(preferences)
    private val sender = FakeMessageSender()
    private val rawRecorder by lazy {
        RawRecorder(
            clock,
            BatteryLevelSource { null },
            db.rawOutbox,
            RawDirectory(db.rawFolder),
            ids,
            Dispatchers.Unconfined,
        )
    }

    private fun TestScope.link() =
        PhoneLink(
            db.outbox,
            db.rawOutbox,
            sender,
            clock,
            SendIntervalSource { Duration.ofMinutes(5) },
            ids,
            lastSent,
            backgroundScope,
        )

    @Test
    fun deleteAllEmptiesTheOutboxAndForgetsTheWatchData() =
        runTest {
            val outbox = db.outbox
            val link = link()
            val builder = BatchBuilder(clock, deviceIds, ids)
            // One batch older than 24 h (dropped, counted), one sent but unacked, one queued mark, an open window.
            outbox.enqueue(batchEndingAt(clock.instant(), id = 100))
            clock.advanceBy(Duration.ofHours(25))
            outbox.enqueue(batchEndingAt(clock.instant(), id = 101))
            link.flush()
            sender.nearbyNode = null
            outbox.enqueueMark(MomentMarkEvent(id = ids.next(), ts = clock.instant()))
            builder.add(HrReading(clock.instant(), ibiMs = listOf(812), ibiStatus = listOf(0)))
            val oldDeviceId = deviceIds.deviceId()
            assertEquals(
                OutboxStatus(pendingBatches = 1, pendingMarks = 1, droppedBatches = 1, droppedMarks = 0),
                outbox.observeStatus().first(),
            )

            DefaultDeleteWatchData(builder, rawRecorder, link, deviceIds)()

            assertEquals(emptyList<Any>(), outbox.pendingBatches())
            assertEquals(emptyList<Any>(), outbox.pendingMarks())
            assertEquals(
                OutboxStatus(pendingBatches = 0, pendingMarks = 0, droppedBatches = 0, droppedMarks = 0),
                outbox.observeStatus().first(),
            )
            assertNull(link.lastSentAt.first())
            assertNull(builder.closeNow())
            assertNotEquals(oldDeviceId, deviceIds.deviceId())
        }

    @Test
    fun deleteAllRemovesTheRawFilesAndTheOpenRawMinute() =
        runTest {
            val link = link()
            val builder = BatchBuilder(clock, deviceIds, ids)
            val finished = rawFileIn(db.rawFolder, UUID(0, 7), clock.instant())
            db.rawOutbox.store { finished }
            rawRecorder.add(HrReading(clock.instant(), ibiMs = listOf(812), ibiStatus = listOf(0)))

            DefaultDeleteWatchData(builder, rawRecorder, link, deviceIds)()

            assertEquals(emptyList<String>(), db.rawOutbox.pending().map { it.fileId })
            assertFalse(finished.file.exists())
            assertEquals(
                emptyList<String>(),
                db.rawFolder
                    .listFiles()
                    ?.map { it.name }
                    .orEmpty(),
            )
            // Nothing of the deleted minute is stored when the collection stops afterwards.
            rawRecorder.closeNow()
            assertEquals(emptyList<String>(), db.rawOutbox.pending().map { it.fileId })
        }

    /** Arousal test hook: every eraser runs, after the main data is gone (release binds none). */
    @Test
    fun deleteAllAlsoRunsEveryEraserAfterTheMainData() =
        runTest {
            val link = link()
            val builder = BatchBuilder(clock, deviceIds, ids)
            db.outbox.enqueue(batchEndingAt(clock.instant(), id = 100))
            val pendingWhenErased = mutableListOf<Int>()
            val erasers = List(2) { WatchDataEraser { pendingWhenErased += db.outbox.pendingBatches().size } }

            DefaultDeleteWatchData(builder, rawRecorder, link, deviceIds, erasers.toSet())()

            assertEquals(listOf(0, 0), pendingWhenErased)
        }

    @Test
    fun collectionGoesOnAfterwardsWithOnlyNewSamplesAndANewDeviceId() =
        runTest {
            val builder = BatchBuilder(clock, deviceIds, ids)
            builder.add(HrReading(clock.instant(), ibiMs = listOf(812), ibiStatus = listOf(0)))
            val oldDeviceId = deviceIds.deviceId()

            DefaultDeleteWatchData(builder, rawRecorder, link(), deviceIds)()
            clock.advanceBy(Duration.ofSeconds(10))
            builder.add(HrReading(clock.instant(), ibiMs = listOf(790), ibiStatus = listOf(0)))
            val batch = checkNotNull(builder.closeNow())

            assertEquals(listOf(790), batch.ibi.map { it.ms })
            assertNotEquals(oldDeviceId, batch.deviceId)
            assertEquals(deviceIds.deviceId(), batch.deviceId)
        }

    @Test
    fun aWindowClosedJustBeforeTheDeleteIsNotStoredAfterIt() =
        runTest {
            val builder = BatchBuilder(clock, deviceIds, ids)
            val delete = DefaultDeleteWatchData(builder, rawRecorder, link(), deviceIds)
            builder.add(HrReading(clock.instant(), ibiMs = listOf(812), ibiStatus = listOf(0)))
            val oldDeviceId = deviceIds.deviceId()
            clock.advanceBy(Duration.ofSeconds(60))
            var closed: SensorBatch? = null

            // The pipeline closed the window (old samples, old deviceId), then the delete ran before the insert.
            val stored =
                db.outbox.store {
                    builder.closeIfDue().also {
                        closed = it
                        delete()
                    }
                }

            assertFalse(stored)
            assertEquals(oldDeviceId, checkNotNull(closed).deviceId)
            assertEquals(emptyList<Any>(), db.outbox.pendingBatches())
        }

    @Test
    fun theOpenWindowStoredOnStopDuringADeleteIsDroppedButLaterWindowsAreKept() =
        runTest {
            val builder = BatchBuilder(clock, deviceIds, ids)
            val delete = DefaultDeleteWatchData(builder, rawRecorder, link(), deviceIds)
            builder.add(HrReading(clock.instant(), ibiMs = listOf(812), ibiStatus = listOf(0)))

            // Stop and delete together: the stop's early close races with the delete and loses.
            assertFalse(db.outbox.store { builder.closeNow().also { delete() } })

            builder.add(HrReading(clock.instant().plusSeconds(5), ibiMs = listOf(790), ibiStatus = listOf(0)))
            assertTrue(db.outbox.store { builder.closeNow() })
            val kept = db.outbox.pendingBatches().single()
            assertTrue(kept.json.contains(deviceIds.deviceId()))
        }
}
