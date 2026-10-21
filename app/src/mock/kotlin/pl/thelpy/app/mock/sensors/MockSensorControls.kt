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
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.WatchConnection
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug menu controls of the simulated watch. A scenario keeps playing after the debug menu is closed (own scope,
 * cancelled by [stop] or by starting another scenario). Without a baseline the detector finds nothing and during the
 * learning period no automatic moments are created, so [prepareSimulatedDetection] runs first.
 */
@Singleton
internal class MockSensorControls
    @Inject
    constructor(
        private val simulator: SimulatedSensorSource,
        private val sensorRepository: SensorRepository,
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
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
                    prepareSimulatedDetection(sensorRepository, settingsRepository, configRepository, clock)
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

/**
 * Instead of simulating the learning period (SPEC §10.3): seeds the simulator's resting baseline and moves the start of
 * the learning period back so that it has ended today. Playing a scenario from the debug menu also turns on the
 * "Dane z czujników" consent, without which the phone stores no watch data (T-073). Mock flavor only.
 */
internal suspend fun prepareSimulatedDetection(
    sensorRepository: SensorRepository,
    settingsRepository: SettingsRepository,
    configRepository: ConfigRepository,
    clock: Clock,
) {
    if (sensorRepository.latestBaseline.first() == null) {
        sensorRepository.saveBaseline(SimulatedSensorSource.simulatedBaseline(clock.instant()))
    }
    val days =
        (configRepository.config.first()?.learningPeriodDays ?: LearningPeriodRepository.DEFAULT_LEARNING_PERIOD_DAYS)
            .toLong()
    val ended = clock.today().minusDays(days)
    settingsRepository.update { settings ->
        val start = settings.learningStartDate
        val learned = if (start != null && !start.isAfter(ended)) settings else settings.copy(learningStartDate = ended)
        learned.copy(consents = learned.consents.copy(sensorData = true))
    }
}
