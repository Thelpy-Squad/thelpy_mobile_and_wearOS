package pl.thelpy.app.mock.sensors

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.mock.assumeSimulatedWatch
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.sensors.SensorBatchSink
import pl.thelpy.core.sensors.SensorDataSource
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

/**
 * T-035a/T-063: simulator → `SensorBatchSink` → windows → `DetectionWorker` (`NaiveStressDetector` + rate limiting) →
 * moments, through the real app graph (in-memory Room, test WorkManager). The baseline is seeded and the learning
 * period ended instead of simulating the 7 learning days.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SimulatedPipelineTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var sink: SensorBatchSink

    @Inject
    lateinit var sensorRepository: SensorRepository

    @Inject
    lateinit var momentRepository: MomentRepository

    @Inject
    lateinit var sensorDataSource: SensorDataSource

    @Inject
    lateinit var watchRepository: WatchRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var configRepository: ConfigRepository

    @Inject
    lateinit var workManager: WorkManager

    private val clock = TestClock(Instant.parse("2026-03-03T18:00:00Z"))
    private val simulator by lazy { SimulatedSensorSource(sink, clock) }

    @Before
    fun inject() {
        assumeSimulatedWatch()
        hiltRule.inject()
        // P07 "Dane z czujników": ingestion needs it (T-072); the test without it turns it off again.
        runBlocking { settingsRepository.update { it.copy(consents = it.consents.copy(sensorData = true)) } }
    }

    private suspend fun seedBaseline() {
        prepareSimulatedDetection(sensorRepository, settingsRepository, configRepository, clock)
    }

    /** Plays [scenario] and waits until the detection of every stored batch has run. */
    private suspend fun play(scenario: SensorScenario): Int =
        simulator.play(scenario, SimulationPace.ACCELERATED).also { workManager.awaitDetectionIdle() }

    @Test
    fun threeMomentsScenarioCreatesExactlyThreeWatchMoments() =
        runTest(timeout = 5.minutes) {
            seedBaseline()

            val stored = play(SensorScenario.THREE_MOMENTS)

            assertEquals(SensorScenario.THREE_MOMENTS.batchCount, stored)
            val moments = momentRepository.moments.first().sortedBy { it.startedAt }
            assertEquals(3, moments.size)
            assertTrue(moments.all { it.source == MomentSource.WATCH && it.status == MomentStatus.TO_DESCRIBE })
            // `NaiveStressDetector.VERSION` (`:app` does not depend on `:core:sensing`).
            assertTrue(moments.all { it.detectorVersion == "naive-1" })
            // Each moment starts within two minutes of its simulated episode (accelerated: timeline ends now).
            val start = clock.instant().minus(SensorScenario.THREE_MOMENTS.duration)
            SensorScenario.THREE_MOMENTS.episodes.zip(moments).forEach { (episode, moment) ->
                val offset = Duration.between(start.plus(episode.from), moment.startedAt).abs()
                assertTrue("moment $moment too far from $episode", offset <= Duration.ofMinutes(2))
            }
        }

    @Test
    fun withoutSensorConsent_theSimulatedWatchIsAcknowledgedButNothingIsStoredOrDetected() =
        runTest(timeout = 5.minutes) {
            seedBaseline()
            settingsRepository.update { it.copy(consents = it.consents.copy(sensorData = false)) }

            val handled = play(SensorScenario.THREE_MOMENTS)

            assertEquals(SensorScenario.THREE_MOMENTS.batchCount, handled)
            assertEquals(emptyList<Any>(), momentRepository.moments.first())
            val start = clock.instant().minus(SensorScenario.THREE_MOMENTS.duration)
            assertEquals(
                emptyList<Any>(),
                sensorRepository.windowsBetween(start.minus(Duration.ofHours(1)), clock.instant()),
            )
        }

    @Test
    fun busRunScenarioCreatesNoMoment() =
        runTest(timeout = 5.minutes) {
            seedBaseline()

            play(SensorScenario.BUS_RUN)

            assertEquals(emptyList<Any>(), momentRepository.moments.first())
            // The run itself produced windows, all of them invalid because of the motion.
            val start = clock.instant().minus(SensorScenario.BUS_RUN.duration)
            val run =
                sensorRepository.windowsBetween(
                    start.plus(Duration.ofMinutes(21)),
                    start.plus(Duration.ofMinutes(24)),
                )
            assertTrue(run.isNotEmpty() && run.none { it.valid })
        }

    @Test
    fun calmDayCreatesNoMomentAndWithoutBaselineNothingIsDetected() =
        runTest(timeout = 5.minutes) {
            play(SensorScenario.THREE_MOMENTS)
            assertEquals(emptyList<Any>(), momentRepository.moments.first())

            seedBaseline()
            clock.advanceBy(Duration.ofHours(6)) // beyond the detection lookback of the first timeline
            play(SensorScenario.CALM_DAY)
            assertEquals(emptyList<Any>(), momentRepository.moments.first())
        }

    @Test
    fun replayingTheSameTimelineIsIdempotent() =
        runTest(timeout = 5.minutes) {
            seedBaseline()
            play(SensorScenario.THREE_MOMENTS)

            // Same clock → same batch ids: nothing is stored twice and no moment is duplicated.
            val storedAgain = play(SensorScenario.THREE_MOMENTS)

            assertEquals(SensorScenario.THREE_MOMENTS.batchCount, storedAgain)
            assertEquals(3, momentRepository.moments.first().size)
        }

    @Test
    fun simulatorIsTheBoundWatchAndItsMarksBecomeManualMoments() =
        runTest {
            assertTrue(sensorDataSource is SimulatedSensorSource)
            assertEquals(WatchConnection.Connected(SimulatedSensorSource.MODEL_NAME), watchRepository.connection.value)

            simulator.mark()

            assertEquals(
                MomentSource.MANUAL,
                momentRepository.moments
                    .first()
                    .single()
                    .source,
            )
        }
}
