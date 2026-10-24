package pl.thelpy.app.debug

import kotlinx.coroutines.flow.StateFlow

/** Error forced on every mock API call (debug menu, SPEC §9.1). */
internal enum class ForcedError { NONE, HTTP_500, OFFLINE }

/** Mock API settings shown in the debug menu. */
internal data class DebugApiSettings(
    val scenario: String,
    val latencyMs: Long,
    val forcedError: ForcedError,
)

/**
 * The debug menu's view of the mock backend (SPEC §9.1). `main` and `debug` code only talk to this interface:
 * the mock flavor implements it with `MockSettings`, the remote flavor with a no-op ([available] = `false`).
 */
internal interface DebugControls {
    /** `false` when there is nothing to control (remote flavor); the debug menu hides the section. */
    val available: Boolean

    /** Scenario ids (`default`, `single-widget`, …), empty when not [available]. */
    val scenarios: List<String>

    /** Selectable latencies in milliseconds. */
    val latencyOptionsMs: List<Long>

    val settings: StateFlow<DebugApiSettings>

    fun setScenario(scenario: String)

    fun setLatency(latencyMs: Long)

    fun setForcedError(error: ForcedError)
}

/** State of the simulated watch scenario started from the debug menu. */
internal sealed interface SensorSimulationState {
    data object Idle : SensorSimulationState

    data class Running(
        val scenario: String,
        val sentBatches: Int,
        val totalBatches: Int,
    ) : SensorSimulationState

    data class Finished(
        val scenario: String,
        val storedBatches: Int,
    ) : SensorSimulationState
}

/**
 * The debug menu's view of the simulated watch (SPEC §10.2, T-035a). Implemented in the mock flavor over
 * `SimulatedSensorSource`; the real watch (remote flavor, mockDebug with `-Pthelpy.realWatch=true`, D-082) has a
 * no-op ([available] = `false`).
 */
internal interface DebugSensorControls {
    val available: Boolean

    /** Scenario ids (`calm-day`, `three-moments`, `bus-run`), empty when not [available]. */
    val scenarios: List<String>

    val simulation: StateFlow<SensorSimulationState>

    val watchConnected: StateFlow<Boolean>

    /** Plays the scenario at accelerated time (its timeline ends now); seeds a baseline if there is none. */
    fun play(scenario: String)

    fun stop()

    fun setWatchConnected(connected: Boolean)
}
