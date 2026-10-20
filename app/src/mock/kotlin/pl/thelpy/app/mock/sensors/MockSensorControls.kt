package pl.thelpy.app.mock.sensors

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.app.debug.DebugSensorControls
import pl.thelpy.app.debug.SensorSimulationState
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.model.WatchConnection
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug menu controls of the simulated watch. A scenario keeps playing after the debug menu is closed (own scope,
 * cancelled by [stop] or by starting another scenario). Without a baseline the detector finds nothing, so the
 * simulator's resting baseline is seeded first (instead of simulating the 7 learning days).
 */
@Singleton
internal class MockSensorControls
    @Inject
    constructor(
        private val simulator: SimulatedSensorSource,
        private val sensorRepository: SensorRepository,
        private val clock: Clock,
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ) : DebugSensorControls {
        private val scope = CoroutineScope(SupervisorJob() + dispatcher)
        private val state = MutableStateFlow<SensorSimulationState>(SensorSimulationState.Idle)
        private var job: Job? = null

        override val available: Boolean = true
        override val scenarios: List<String> = SensorScenario.entries.map { it.id }
        override val simulation: StateFlow<SensorSimulationState> = state.asStateFlow()
        override val watchConnected: StateFlow<Boolean> =
            simulator.connection
                .map { it is WatchConnection.Connected }
                .stateIn(scope, SharingStarted.Eagerly, simulator.connection.value is WatchConnection.Connected)

        override fun play(scenario: String) {
            val selected = SensorScenario.fromId(scenario) ?: return
            job?.cancel()
            job =
                scope.launch {
                    if (sensorRepository.latestBaseline.first() == null) {
                        sensorRepository.saveBaseline(SimulatedSensorSource.simulatedBaseline(clock.instant()))
                    }
                    state.value = SensorSimulationState.Running(selected.id, 0, selected.batchCount)
                    val stored =
                        simulator.play(selected, SimulationPace.ACCELERATED) { sent ->
                            state.value = SensorSimulationState.Running(selected.id, sent, selected.batchCount)
                        }
                    state.value = SensorSimulationState.Finished(selected.id, stored)
                }
        }

        override fun stop() {
            job?.cancel()
            job = null
            state.value = SensorSimulationState.Idle
        }

        override fun setWatchConnected(connected: Boolean) {
            simulator.setConnected(connected)
        }
    }
