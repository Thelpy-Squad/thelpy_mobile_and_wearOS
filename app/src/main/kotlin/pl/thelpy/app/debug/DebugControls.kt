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
