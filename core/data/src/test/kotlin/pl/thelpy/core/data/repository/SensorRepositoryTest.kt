package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensors.SensorDataSource
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.UUID

class SensorRepositoryTest : DataTest() {
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val repository by lazy {
        LocalSensorRepository(db, SignalPipeline(), moments, DetectionRequester {}, clock, io)
    }
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")

    /** Calm signal: a beat every 800 ms, EDA every second, low motion every 5 s, covering `[from, from + seconds)`. */
    private fun batch(
        from: Instant,
        seconds: Long,
        id: UUID = UUID.randomUUID(),
    ): SensorBatch {
        val beats = (1 until seconds * 1000 / IBI_MS).map { IbiSample(from.plusMillis(it * IBI_MS), IBI_MS.toInt(), 0) }
        val eda = (0 until seconds).map { EdaSample(from.plusSeconds(it), 2.0f) }
        val motion = (0 until seconds step 5).map { MotionSample(from.plusSeconds(it), 0.01f) }
        return SensorBatch(id, "watch-1", from.plusSeconds(seconds), beats, eda, motion)
    }

    @Test
    fun ingestIsIdempotentByBatchId() =
        runTest {
            val batch = batch(t0, seconds = 120)

            assertTrue(repository.ingest(batch))
            val stored = db.sensorSampleDao().ibiBetween(t0, t0.plusSeconds(120)).size
            assertTrue(repository.ingest(batch))

            assertEquals(batch.ibi.size, stored)
            assertEquals(stored, db.sensorSampleDao().ibiBetween(t0, t0.plusSeconds(120)).size)
            assertTrue(db.sensorBatchDao().isStored(batch.batchId.toString()))
        }

    @Test
    fun windowsAreComputedAndCompletedByTheNextBatch() =
        runTest {
            repository.ingest(batch(t0, seconds = 120))

            val afterFirst = repository.windowsBetween(t0, t0.plusSeconds(300)).associateBy { it.windowStart }
            assertEquals(
                listOf(true, true, true),
                (0L..60L step 30).map { afterFirst.getValue(t0.plusSeconds(it)).valid },
            )
            // [90 s, 150 s) has only half of its beats yet.
            assertFalse(afterFirst.getValue(t0.plusSeconds(90)).valid)
            assertEquals(75.0, checkNotNull(afterFirst.getValue(t0).meanHr), 0.01)

            repository.ingest(batch(t0.plusSeconds(120), seconds = 120))

            val afterSecond = repository.windowsBetween(t0, t0.plusSeconds(300)).associateBy { it.windowStart }
            assertTrue(afterSecond.getValue(t0.plusSeconds(90)).valid)
            assertEquals(afterSecond.values.toList(), repository.observeWindows(t0, t0.plusSeconds(300)).first())
        }

    @Test
    fun watchMarkBecomesAManualMomentOnce() =
        runTest {
            val event = MomentMarkEvent(UUID.randomUUID(), t0.plusSeconds(30))

            repository.mark(event)
            repository.mark(event)

            val moment = moments.moments.first().single()
            assertEquals(event.id.toString(), moment.id)
            assertEquals(MomentSource.MANUAL, moment.source)
            assertEquals(event.ts, moment.startedAt)
        }

    @Test
    fun retentionDeletesRawDataButKeepsWindows() =
        runTest {
            val batch = batch(t0, seconds = 120)
            repository.ingest(batch)
            val windows = repository.windowsBetween(t0.minusSeconds(120), t0.plusSeconds(300)).size

            val deleted = repository.deleteRawDataBefore(t0.plus(Duration.ofDays(1)))

            assertTrue(deleted > 0)
            assertEquals(emptyList<Any>(), db.sensorSampleDao().ibiBetween(t0, t0.plusSeconds(120)))
            assertFalse(db.sensorBatchDao().isStored(batch.batchId.toString()))
            assertEquals(windows, repository.windowsBetween(t0.minusSeconds(120), t0.plusSeconds(300)).size)
        }

    @Test
    fun baselineRoundTrip() =
        runTest {
            assertNull(repository.latestBaseline.first())
            val baseline =
                Baseline(t0, rmssdMedian = 40.0, rmssdMad = 5.0, hrMedian = 70.0, hrMad = 4.0, daysOfData = 7)

            repository.saveBaseline(baseline)

            assertEquals(baseline, repository.latestBaseline.first())
        }

    @Test
    fun watchConnectionComesFromTheSensorSourceIfBound() {
        assertEquals(WatchConnection.Disconnected, DefaultWatchRepository(Optional.empty()).connection.value)

        val connection = MutableStateFlow<WatchConnection>(WatchConnection.Connected("Galaxy Watch8"))
        val source =
            object : SensorDataSource {
                override val batches = emptyFlow<SensorBatch>()
                override val marks = emptyFlow<MomentMarkEvent>()
                override val connection = connection
            }
        val repository = DefaultWatchRepository(Optional.of(source))
        assertEquals(WatchConnection.Connected("Galaxy Watch8"), repository.connection.value)
        connection.value = WatchConnection.Disconnected
        assertEquals(WatchConnection.Disconnected, repository.connection.value)
    }

    @Test
    fun withoutTheSensorDataConsentBatchesAreAcknowledgedButNotStored() =
        runTest {
            val settings = FakeSettingsRepository(AppSettings(consents = Consents(sensorData = false)))
            val sink = ConsentGatedSensorBatchSink(repository, settings)
            val dropped = batch(t0, seconds = 120)

            assertTrue(sink.ingest(dropped))

            assertFalse(db.sensorBatchDao().isStored(dropped.batchId.toString()))
            assertEquals(emptyList<Any>(), db.sensorSampleDao().ibiBetween(t0, t0.plusSeconds(120)))
            assertEquals(emptyList<Any>(), repository.windowsBetween(t0, t0.plusSeconds(300)))

            // Turned on in P29: the next batch is stored.
            settings.update { it.copy(consents = it.consents.copy(sensorData = true)) }
            val stored = batch(t0.plusSeconds(120), seconds = 120)
            assertTrue(sink.ingest(stored))
            assertTrue(db.sensorBatchDao().isStored(stored.batchId.toString()))
        }

    @Test
    fun watchMarksAreRecordedWithoutTheSensorDataConsent() =
        runTest {
            val sink = ConsentGatedSensorBatchSink(repository, FakeSettingsRepository())

            sink.mark(MomentMarkEvent(UUID.randomUUID(), t0))

            assertEquals(
                MomentSource.MANUAL,
                moments.moments
                    .first()
                    .single()
                    .source,
            )
        }

    private companion object {
        const val IBI_MS = 800L
    }
}
