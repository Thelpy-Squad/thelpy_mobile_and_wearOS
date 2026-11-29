package pl.thelpy.core.data.sensing

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.repository.LocalSensorRepository
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.sensing.NaiveStressDetector
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.jvm.SyntheticSignal
import pl.thelpy.core.testing.jvm.edaSamples
import pl.thelpy.core.testing.jvm.ibiSamples
import pl.thelpy.core.testing.jvm.motionSamples
import pl.thelpy.core.testing.jvm.syntheticSignal
import java.time.Duration
import java.time.Instant
import java.util.UUID

class MomentDetectionTest : DataTest() {
    private val t0 = Instant.parse("2026-03-02T08:00:00Z")
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val detection by lazy {
        MomentDetection(db, NaiveStressDetector(), SignalPipeline(), moments, io)
    }
    private val sensors by lazy {
        LocalSensorRepository(
            db,
            SignalPipeline(),
            moments,
            DetectionRequester { from, until -> detection.detect(until, changedFrom = from) },
            FakeSettingsRepository(AppSettings(consents = Consents(sensorData = true))),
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

    private val stressed: SyntheticSignal =
        syntheticSignal(duration = Duration.ofMinutes(40), start = t0, seed = 3) {
            stress(from = Duration.ofMinutes(15), length = Duration.ofMinutes(5))
        }

    /** Cuts [signal] into 60 s batches, like the watch sends them. */
    private fun batches(signal: SyntheticSignal): List<SensorBatch> {
        val ibi = signal.ibiSamples()
        val eda = signal.edaSamples()
        val motion = signal.motionSamples()
        val minutes = signal.duration.toMinutes()
        return (0 until minutes).map { minute ->
            val from = signal.start.plus(Duration.ofMinutes(minute))
            val to = from.plus(Duration.ofMinutes(1))
            SensorBatch(
                batchId = UUID.nameUUIDFromBytes("batch-$minute".toByteArray()),
                deviceId = "watch-1",
                sentAt = to,
                ibi = ibi.filter { it.ts >= from && it.ts < to },
                eda = eda.filter { it.ts >= from && it.ts < to },
                motion = motion.filter { it.ts >= from && it.ts < to },
            )
        }
    }

    @Test
    fun oneEpisodeFedBatchByBatchBecomesExactlyOneWatchMoment() =
        runTest {
            sensors.saveBaseline(baseline)

            batches(stressed).forEach { assertTrue(sensors.ingest(it)) }

            val moment = moments.moments.first().single()
            assertEquals(MomentSource.WATCH, moment.source)
            assertEquals(NaiveStressDetector.VERSION, moment.detectorVersion)
            val offset = Duration.between(t0.plus(Duration.ofMinutes(15)), moment.startedAt).abs()
            assertTrue("moment at ${moment.startedAt}", offset <= Duration.ofMinutes(1))
        }

    @Test
    fun rerunningDetectionOverTheSameRangeCreatesNothingNew() =
        runTest {
            sensors.saveBaseline(baseline)
            batches(stressed).forEach { sensors.ingest(it) }
            val end = t0.plus(stressed.duration)

            assertEquals(emptyList<Any>(), detection.detect(end))
            assertEquals(emptyList<Any>(), detection.detect(end.minus(Duration.ofMinutes(10))))
            assertEquals(1, moments.moments.first().size)
        }

    @Test
    fun withoutBaselineNothingIsDetected() =
        runTest {
            batches(stressed).forEach { sensors.ingest(it) }

            assertEquals(emptyList<Any>(), moments.moments.first())
        }

    @Test
    fun anEpisodeCutByTheStartOfTheLookbackIsNotRecordedAgainWithAnotherStart() =
        runTest {
            batches(stressed).forEach { sensors.ingest(it) }
            sensors.saveBaseline(baseline)

            // The range starts in the middle of the episode: its tail is not a new moment.
            val cutInside = t0.plus(Duration.ofMinutes(17)).plus(MomentDetection.LOOKBACK)
            assertEquals(emptyList<Any>(), detection.detect(cutInside))

            // A range covering the whole episode records it once.
            val created = detection.detect(t0.plus(stressed.duration))
            assertEquals(1, created.size)
            assertEquals(created, moments.moments.first())
        }

    @Test
    fun momentIdIsStablePerDetectorVersionAndStart() {
        val candidate =
            MomentCandidate(t0, t0.plusSeconds(120), confidence = 0.6, detectorVersion = "naive-1")

        assertEquals(MomentDetection.momentId(candidate), MomentDetection.momentId(candidate.copy(confidence = 0.8)))
        assertTrue(
            MomentDetection.momentId(candidate) !=
                MomentDetection.momentId(candidate.copy(startedAt = t0.minusSeconds(30))),
        )
    }
}
