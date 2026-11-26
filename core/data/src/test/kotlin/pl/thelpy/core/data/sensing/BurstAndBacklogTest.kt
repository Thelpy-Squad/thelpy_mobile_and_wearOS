package pl.thelpy.core.data.sensing

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.repository.LocalSensorRepository
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.data.work.DetectionWorker
import pl.thelpy.core.data.work.PendingDetections
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.notifications.ThelpyNotifier
import pl.thelpy.core.sensing.NaiveStressDetector
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensing.StressDetector
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeLearningPeriodRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.SyntheticSignal
import pl.thelpy.core.testing.jvm.edaSamples
import pl.thelpy.core.testing.jvm.ibiSamples
import pl.thelpy.core.testing.jvm.motionSamples
import pl.thelpy.core.testing.jvm.syntheticSignal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * W-005: the watch sends its pending 60 s batches together every 5 minutes (a burst of 5) and up to 1440 after a long
 * disconnect. The whole phone path runs here with a [pl.thelpy.core.testing.jvm.TestClock]: ingest (real Room and
 * pipeline) → coalesced detection requests ([PendingDetections]) → `DetectionWorker` → `NaiveStressDetector` → rate
 * limiting → notifications (Robolectric). Each queued request is run as its worker would be, in order.
 */
class BurstAndBacklogTest : DataTest() {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val monday = LocalDate.of(2026, 3, 2)

    /** Monday 09:00 in Warsaw: outside the default quiet hours, the whole day ahead. */
    private val t0: Instant = monday.atTime(LocalTime.of(9, 0)).atZone(WARSAW_ZONE).toInstant()
    private val detector = CountingDetector()
    private val pipeline = SignalPipeline()
    private val settings =
        FakeSettingsRepository(AppSettings(consents = Consents(notifications = true, sensorData = true)))
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val orchestrator by lazy {
        DetectionOrchestrator(
            db,
            MomentDetection(db, detector, pipeline, moments, io),
            FakeLearningPeriodRepository(LearningPeriod.Completed(monday.minusDays(14), monday.minusDays(7))),
            settings,
            FakeConfigRepository(TestData.config),
            ThelpyNotifier(app),
            FakeArousalTestRepository(enabled = false),
            clock,
        )
    }
    private val pending = PendingDetections()

    /** Worker inputs, as `WorkManagerDetectionRequester` enqueues them (one per stored batch). */
    private val queued = mutableListOf<Data>()
    private val sensors by lazy {
        LocalSensorRepository(
            db,
            pipeline,
            moments,
            DetectionRequester { from, until ->
                val range = DetectionRange(from, until)
                queued += DetectionWorker.input(range, pending.add(range))
            },
            settings,
            PhoneBatteryLog(
                ApplicationProvider.getApplicationContext(),
                FakeArousalTestRepository(enabled = false),
                io,
            ),
            clock,
            io,
        )
    }

    /** Resting baseline of the default synthetic signal (800 ± 25 ms), with MADs wide enough that rest never qualifies. */
    private val baseline =
        Baseline(t0, rmssdMedian = 35.0, rmssdMad = 6.0, hrMedian = 75.0, hrMad = 3.0, daysOfData = 7)

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun aBurstOfFiveBatches_correctWindows_oneDetectionPass_atMostOneNotification() =
        runTest {
            sensors.saveBaseline(baseline)
            // 10 minutes = two watch flushes; a stress episode in the second one.
            val signal =
                syntheticSignal(duration = Duration.ofMinutes(10), start = t0, seed = 3) {
                    stress(from = Duration.ofSeconds(330), length = Duration.ofMinutes(4))
                }
            val (calm, stressed) = batches(signal).chunked(BURST)

            clock.setTo(t0.plus(Duration.ofMinutes(5)).plusSeconds(FLUSH_DELAY_S))
            calm.forEach { assertTrue(sensors.ingest(it)) }
            assertEquals(BURST, runQueuedWorkers())
            assertEquals(1, detector.scans)
            assertTrue(moments.moments.first().isEmpty())

            clock.setTo(signal.end.plusSeconds(FLUSH_DELAY_S))
            stressed.forEach { assertTrue(sensors.ingest(it)) }
            assertEquals(BURST, runQueuedWorkers())

            // One pass over the windows per burst, not one per batch.
            assertEquals(2, detector.scans)
            val moment = moments.moments.first().single()
            assertEquals(MomentSource.WATCH, moment.source)
            // Window time: within a minute of the simulated episode, minutes before the processing time.
            val offset = Duration.between(t0.plusSeconds(330), moment.startedAt).abs()
            assertTrue("moment at ${moment.startedAt}", offset <= Duration.ofMinutes(1))
            assertEquals(1, notifications.allNotifications.size)
            // The stored windows are the ones of the whole signal computed at once.
            assertEquals(referenceWindows(signal), storedWindows(signal))

            // The watch resends the burst (no ack arrived): nothing is stored, detected or shown again.
            stressed.forEach { assertTrue(sensors.ingest(it)) }
            assertTrue(queued.isEmpty())
            assertEquals(1, moments.moments.first().size)
            assertEquals(1, notifications.allNotifications.size)
        }

    @Test
    fun aBurstArrivingOutOfOrder_givesTheSameWindows() =
        runTest {
            val signal =
                syntheticSignal(duration = Duration.ofMinutes(5), start = t0, seed = 5) {
                    stress(from = Duration.ofMinutes(1), length = Duration.ofMinutes(3))
                }
            clock.setTo(signal.end.plusSeconds(FLUSH_DELAY_S))

            batches(signal).reversed().forEach { assertTrue(sensors.ingest(it)) }

            assertEquals(referenceWindows(signal), storedWindows(signal))
        }

    @Test
    fun eachRequestRunsOnItsOwnAfterAProcessRestart_sameResultWithOneNotification() =
        runTest {
            sensors.saveBaseline(baseline)
            val signal =
                syntheticSignal(duration = Duration.ofMinutes(5), start = t0, seed = 3) {
                    stress(from = Duration.ofSeconds(30), length = Duration.ofMinutes(4))
                }
            clock.setTo(signal.end.plusSeconds(FLUSH_DELAY_S))
            batches(signal).forEach { assertTrue(sensors.ingest(it)) }

            // The process died before the workers ran: the in-memory queue is gone, every request runs its own range.
            assertEquals(BURST, runQueuedWorkers(PendingDetections()))

            assertEquals(BURST, detector.scans)
            assertEquals(1, moments.moments.first().size)
            assertEquals(1, notifications.allNotifications.size)
        }

    @Test
    fun aBacklogOf300BatchesWithThreeEpisodes_savesThreeMomentsSilently() =
        runTest {
            sensors.saveBaseline(baseline)
            // Five hours of data synced at once after the watch was out of range; episodes 1 h or more apart.
            val signal = backlogSignal(episodeMinutes = listOf(60L, 150L, 240L))
            clock.setTo(signal.end.plusSeconds(FLUSH_DELAY_S))

            val batches = batches(signal)
            assertEquals(BACKLOG, batches.size)
            batches.forEach { assertTrue(sensors.ingest(it)) }
            assertEquals(BACKLOG, runQueuedWorkers())

            assertEquals(1, detector.scans)
            val saved = moments.moments.first().sortedBy { it.startedAt }
            assertEquals(3, saved.size)
            assertTrue(saved.all { it.source == MomentSource.WATCH })
            // Timestamped with their window time (hours ago), not with the time the backlog was processed.
            listOf(60L, 150L, 240L).zip(saved).forEach { (minute, moment) ->
                val offset = Duration.between(t0.plus(Duration.ofMinutes(minute)), moment.startedAt).abs()
                assertTrue("moment at ${moment.startedAt}", offset <= Duration.ofMinutes(1))
            }
            assertTrue(notifications.allNotifications.isEmpty())
            assertEquals(referenceWindows(signal), storedWindows(signal))
        }

    @Test
    fun aBacklogArrivingOutOfOrder_savesTheSameMomentsSilently() =
        runTest {
            sensors.saveBaseline(baseline)
            val signal = backlogSignal(episodeMinutes = listOf(60L, 150L, 240L))
            clock.setTo(signal.end.plusSeconds(FLUSH_DELAY_S))

            batches(signal).shuffled(java.util.Random(SHUFFLE_SEED)).forEach { assertTrue(sensors.ingest(it)) }
            runQueuedWorkers()

            assertEquals(3, moments.moments.first().size)
            assertTrue(notifications.allNotifications.isEmpty())
        }

    @Test
    fun aBacklogEndingWithAFreshEpisode_asksOnlyAboutTheFreshOne() =
        runTest {
            sensors.saveBaseline(baseline)
            // The last episode starts 10 minutes before the backlog arrives: younger than 15 minutes.
            val signal = backlogSignal(episodeMinutes = listOf(60L, 150L, 290L))
            clock.setTo(signal.end)

            batches(signal).forEach { assertTrue(sensors.ingest(it)) }
            runQueuedWorkers()

            assertEquals(3, moments.moments.first().size)
            assertEquals(1, notifications.allNotifications.size)
        }

    private fun backlogSignal(episodeMinutes: List<Long>): SyntheticSignal =
        syntheticSignal(duration = Duration.ofMinutes(BACKLOG.toLong()), start = t0, seed = 3) {
            episodeMinutes.forEach { stress(from = Duration.ofMinutes(it), length = Duration.ofMinutes(5)) }
        }

    /** Cuts [signal] into 60 s batches, like the watch builds them; `sentAt` is the end of each minute. */
    private fun batches(signal: SyntheticSignal): List<SensorBatch> {
        val ibi = signal.ibiSamples().groupBy { minuteOf(signal, it.ts) }
        val eda = signal.edaSamples().groupBy { minuteOf(signal, it.ts) }
        val motion = signal.motionSamples().groupBy { minuteOf(signal, it.ts) }
        return (0 until signal.duration.toMinutes()).map { minute ->
            SensorBatch(
                batchId = UUID.nameUUIDFromBytes("batch-$minute".toByteArray()),
                deviceId = "watch-1",
                sentAt = signal.start.plus(Duration.ofMinutes(minute + 1)),
                ibi = ibi[minute].orEmpty(),
                eda = eda[minute].orEmpty(),
                motion = motion[minute].orEmpty(),
            )
        }
    }

    private fun minuteOf(
        signal: SyntheticSignal,
        ts: Instant,
    ): Long = Duration.between(signal.start, ts).toMinutes()

    /** Complete windows of the whole signal, computed in one go. */
    private fun referenceWindows(signal: SyntheticSignal): List<SensorWindow> =
        pipeline.windows(signal.ibiSamples(), signal.edaSamples(), signal.motionSamples(), signal.start, signal.end)

    /** Stored windows that lie completely inside the signal. */
    private suspend fun storedWindows(signal: SyntheticSignal): List<SensorWindow> =
        sensors.windowsBetween(signal.start, signal.end.minus(pipeline.params.windowLength).plusMillis(1))

    /** Runs every queued request as its `DetectionWorker` would, oldest first; returns how many ran. */
    private suspend fun runQueuedWorkers(store: PendingDetections = pending): Int {
        val inputs = queued.toList()
        queued.clear()
        inputs.forEach { assertEquals(ListenableWorker.Result.success(), worker(it, store).doWork()) }
        return inputs.size
    }

    private fun worker(
        input: Data,
        store: PendingDetections,
    ): DetectionWorker {
        val factory =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker = DetectionWorker(appContext, workerParameters, orchestrator, store)
            }
        return TestListenableWorkerBuilder<DetectionWorker>(app)
            .setWorkerFactory(factory)
            .setInputData(input)
            .build()
    }

    /** The real detector, counting how often it scans windows. */
    private class CountingDetector(
        private val delegate: StressDetector = NaiveStressDetector(),
    ) : StressDetector by delegate {
        var scans = 0

        override fun detect(
            windows: List<SensorWindow>,
            baseline: Baseline,
        ): List<MomentCandidate> = delegate.detect(windows, baseline).also { scans++ }
    }

    private companion object {
        const val BURST = 5
        const val BACKLOG = 300
        const val FLUSH_DELAY_S = 5L
        const val SHUFFLE_SEED = 42L
    }
}
