package pl.thelpy.app.mock.sensors

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.debug.DebugSensorControls
import pl.thelpy.app.debug.SensorSimulationState
import pl.thelpy.app.mock.assumeSimulatedWatch
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.model.WatchConnection
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

/** T-028: the debug menu's sensor controls drive the simulated watch of the mock flavor. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class MockSensorControlsTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var controls: DebugSensorControls

    @Inject lateinit var sensorRepository: SensorRepository

    @Inject lateinit var watchRepository: WatchRepository

    @Before
    fun inject() {
        assumeSimulatedWatch()
        hiltRule.inject()
    }

    @Test
    fun playSeedsTheBaselineAndRunsTheScenarioToTheEnd() =
        runTest(timeout = 2.minutes) {
            assertTrue(controls is MockSensorControls)
            assertEquals(SensorScenario.entries.map { it.id }, controls.scenarios)

            controls.play(SensorScenario.BUS_RUN.id)

            // The scenario runs on the controls' own scope in real (accelerated) time.
            val finished =
                withContext(Dispatchers.Default) {
                    withTimeout(1.minutes) { controls.simulation.first { it is SensorSimulationState.Finished } }
                }
            assertEquals(SensorSimulationState.Finished("bus-run", SensorScenario.BUS_RUN.batchCount), finished)
            assertNotNull(sensorRepository.latestBaseline.first())

            controls.stop()
            assertEquals(SensorSimulationState.Idle, controls.simulation.value)
        }

    @Test
    fun watchConnectionToggle() =
        runTest {
            controls.setWatchConnected(false)
            assertEquals(WatchConnection.Disconnected, watchRepository.connection.value)

            controls.setWatchConnected(true)
            assertEquals(WatchConnection.Connected(SimulatedSensorSource.MODEL_NAME), watchRepository.connection.value)
        }
}
