package pl.thelpy.core.data.repository

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.sensing.DetectionRange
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
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.model.WatchStatus
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensors.SensorDataSource
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.UUID

class SensorRepositoryTest : DataTest() {
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(sensorData = true)))
    private val detectionRequests = mutableListOf<DetectionRange>()
    private val repository by lazy { sensorRepository(settings) }

    private fun sensorRepository(settingsRepository: SettingsRepository) =
        LocalSensorRepository(
            db,
            SignalPipeline(),
            moments,
            DetectionRequester { from, until -> detectionRequests += DetectionRange(from, until) },
            settingsRepository,
            PhoneBatteryLog(
                ApplicationProvider.getApplicationContext(),
                FakeArousalTestRepository(enabled = false),
                io,
            ),
            clock,
            io,
        )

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
    fun withoutSensorConsent_theBatchIsAcknowledgedButNothingIsStoredOrDetected() =
        runTest {
            settings.update { it.copy(consents = Consents(notifications = true, momentCounters = true)) }
            val batch = batch(t0, seconds = 120)

            // true = handled: the watch may drop the batch instead of resending it (D-036 ack contract).
            assertTrue(repository.ingest(batch))

            assertFalse(db.sensorBatchDao().isStored(batch.batchId.toString()))
            assertEquals(emptyList<Any>(), db.sensorSampleDao().ibiBetween(t0, t0.plusSeconds(120)))
            assertEquals(emptyList<Any>(), db.sensorSampleDao().edaBetween(t0, t0.plusSeconds(120)))
            assertEquals(emptyList<Any>(), db.sensorSampleDao().motionBetween(t0, t0.plusSeconds(120)))
            assertEquals(
                emptyList<SensorWindow>(),
                repository.windowsBetween(t0.minusSeconds(300), t0.plusSeconds(300)),
            )
            assertEquals(emptyList<DetectionRange>(), detectionRequests)
        }

    @Test
    fun withdrawingTheConsentStopsIngestion_givingItAgainResumesIt() =
        runTest {
            assertTrue(repository.ingest(batch(t0, seconds = 60)))
            assertEquals(1, detectionRequests.size)

            settings.update { it.copy(consents = it.consents.copy(sensorData = false)) }
            val discarded = batch(t0.plusSeconds(60), seconds = 60)
            assertTrue(repository.ingest(discarded))
            assertFalse(db.sensorBatchDao().isStored(discarded.batchId.toString()))
            assertEquals(1, detectionRequests.size)

            settings.update { it.copy(consents = it.consents.copy(sensorData = true)) }
            val resumed = batch(t0.plusSeconds(120), seconds = 60)
            assertTrue(repository.ingest(resumed))
            assertTrue(db.sensorBatchDao().isStored(resumed.batchId.toString()))
            assertEquals(2, detectionRequests.size)
        }

    @Test
    fun unreadableConsent_storesNothingAndIsNotAcknowledged() =
        runTest {
            val broken =
                object : SettingsRepository {
                    override val settings = flow<AppSettings> { throw IOException("datastore") }

                    override suspend fun update(transform: (AppSettings) -> AppSettings) = Unit
                }
            val batch = batch(t0, seconds = 60)

            assertFalse(sensorRepository(broken).ingest(batch))

            assertFalse(db.sensorBatchDao().isStored(batch.batchId.toString()))
            assertEquals(emptyList<DetectionRange>(), detectionRequests)
        }

    @Test
    fun allIbisOfOneWatchDataPointAreStoredInOrderAndUsed() =
        runTest {
            // The watch stamps the IBIs of one heart-rate data point with the data point's time, which ends them (M9
            // brief §3): here every data point carries 4 IBIs (790, 800, 810, 800 ms), 19 points, 60.8 s in total.
            val pattern = listOf(790, 800, 810, 800)
            val ibi =
                (0 until 19).flatMap { point ->
                    val ts = t0.plusMillis((point + 1) * pattern.sum().toLong())
                    pattern.map { ms -> IbiSample(ts, ms, 0) }
                }
            val motion = (0L until 60L step 5).map { MotionSample(t0.plusSeconds(it), 0.01f) }
            val batch = SensorBatch(UUID.randomUUID(), "watch-1", t0.plusSeconds(60), ibi, emptyList(), motion)

            assertTrue(repository.ingest(batch))

            // D-092: each beat is stored at its own end time, rebuilt from the intervals.
            val stored = db.sensorSampleDao().ibiBetween(t0, t0.plusSeconds(61))
            assertEquals(76, stored.size)
            val ends = ibi.runningFold(0L) { elapsed, beat -> elapsed + beat.ms }.drop(1)
            assertEquals(ends.zip(ibi) { end, beat -> t0.plusMillis(end) to beat.ms }, stored.map { it.ts to it.ibiMs })
            assertTrue(stored.all { it.seq == 0 })
            // The beats of [t0, t0 + 60 s) make up the window: complete coverage, 75 bpm and successive differences of
            // 10 ms (all 4 beats of a point on one instant would leave other windows empty).
            val window = repository.windowsBetween(t0, t0.plusSeconds(1)).single()
            assertTrue(window.valid)
            // 75 of the 76 beats end inside the window (the last one at 60.8 s), so the mean is 75 bpm ± 0.02.
            assertEquals(75.0, checkNotNull(window.meanHr), 0.05)
            assertEquals(10.0, checkNotNull(window.rmssd), 0.01)
        }

    @Test
    fun watchMarkIsRecordedWithoutSensorConsent() =
        runTest {
            // "Oznacz moment" is the patient's own input (like the phone button), not sensor data.
            settings.update { it.copy(consents = Consents()) }

            repository.mark(MomentMarkEvent(UUID.randomUUID(), t0))

            assertEquals(
                MomentSource.MANUAL,
                moments.moments
                    .first()
                    .single()
                    .source,
            )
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
        assertEquals(WatchConnection.Disconnected, DefaultWatchRepository(Optional.empty(), db, clock).connection.value)

        val connection = MutableStateFlow<WatchConnection>(WatchConnection.Connected("Galaxy Watch8"))
        val source =
            object : SensorDataSource {
                override val batches = emptyFlow<SensorBatch>()
                override val marks = emptyFlow<MomentMarkEvent>()
                override val connection = connection
            }
        val repository = DefaultWatchRepository(Optional.of(source), db, clock)
        assertEquals(WatchConnection.Connected("Galaxy Watch8"), repository.connection.value)
        connection.value = WatchConnection.Disconnected
        assertEquals(WatchConnection.Disconnected, repository.connection.value)
    }

    @Test
    fun lastBatchAtIsTheReceiptTimeOfTheNewestStoredBatch() =
        runTest {
            val watch = DefaultWatchRepository(Optional.empty(), db, clock)
            assertNull(watch.lastBatchAt.first())

            // A backlog batch (old window, old sentAt) counts by the time the phone stored it.
            clock.setTo(t0.plusSeconds(3_600))
            assertTrue(repository.ingest(batch(t0, seconds = 60)))
            assertEquals(t0.plusSeconds(3_600), watch.lastBatchAt.first())

            clock.advanceBy(Duration.ofMinutes(5))
            val second = batch(t0.plusSeconds(60), seconds = 60)
            assertTrue(repository.ingest(second))
            assertEquals(t0.plusSeconds(3_900), watch.lastBatchAt.first())

            // A resent duplicate and a batch discarded without the consent leave no new receipt.
            clock.advanceBy(Duration.ofMinutes(5))
            assertTrue(repository.ingest(second))
            settings.update { it.copy(consents = it.consents.copy(sensorData = false)) }
            assertTrue(repository.ingest(batch(t0.plusSeconds(120), seconds = 60)))
            assertEquals(t0.plusSeconds(3_900), watch.lastBatchAt.first())
        }

    @Test
    fun watchStatusCombinesTheSourceAndTheStoredBatches() =
        runTest {
            val connection = MutableStateFlow<WatchConnection>(WatchConnection.Connected("Galaxy Watch8"))
            val source =
                object : SensorDataSource {
                    override val batches = emptyFlow<SensorBatch>()
                    override val marks = emptyFlow<MomentMarkEvent>()
                    override val connection = connection
                }
            val watch = DefaultWatchRepository(Optional.of(source), db, clock)
            assertEquals(WatchStatus.Connected("Galaxy Watch8", null), watch.status.first())

            val storedAt = clock.instant()
            assertTrue(repository.ingest(batch(t0, seconds = 60)))
            assertEquals(WatchStatus.Connected("Galaxy Watch8", storedAt), watch.status.first())

            clock.advanceBy(WatchStaleness.STALE_AFTER.plusSeconds(1))
            assertEquals(WatchStatus.Stale("Galaxy Watch8", storedAt), watch.status.first())

            connection.value = WatchConnection.Disconnected
            assertEquals(WatchStatus.Disconnected, watch.status.first())
        }

    private companion object {
        const val IBI_MS = 800L
    }
}
