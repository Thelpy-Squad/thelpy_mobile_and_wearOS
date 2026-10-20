package pl.thelpy.app.mock

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.thelpy.app.debug.DebugApiSettings
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.app.debug.ForcedError
import javax.inject.Inject
import javax.inject.Singleton

/** Mock backend scenarios (SPEC §9.1); [id] is the fixture directory under `assets/api/`. */
internal enum class MockScenario(
    val id: String,
) {
    DEFAULT("default"),

    /** Only WELLBEING_RATING enabled. */
    SINGLE_WIDGET("single-widget"),

    /** A session today at 17:00. */
    SESSION_DAY("session-day"),
    THERAPY_ENDED("therapy-ended"),
    EMPTY_TASKS("empty-tasks"),

    /** Every endpoint answers `500`. */
    SERVER_ERROR("server-error"),

    /** The valid link code answers `410 EXPIRED_CODE` as well. */
    EXPIRED_CODE("expired-code"),

    /**
     * The server rejected the session (T-045): every call except linking answers `401 UNAUTHORIZED`, the token
     * refresh too, so the app clears the tokens and shows P03 with the explanation. Linking still works.
     */
    SESSION_EXPIRED("session-expired"),
    ;

    companion object {
        fun fromId(id: String?): MockScenario = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * Scenario, latency and forced error of the mock backend: in memory for [MockInterceptor], persisted in the mock
 * flavor's own `SharedPreferences` so a choice survives restarts. Exposed to the debug menu as [DebugControls].
 */
@Singleton
internal class MockSettings
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : DebugControls {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        private val state = MutableStateFlow(read())

        override val available: Boolean = true
        override val scenarios: List<String> = MockScenario.entries.map { it.id }
        override val latencyOptionsMs: List<Long> = LATENCY_OPTIONS_MS
        override val settings: StateFlow<DebugApiSettings> = state.asStateFlow()

        val scenario: MockScenario get() = MockScenario.fromId(state.value.scenario)

        override fun setScenario(scenario: String) {
            val known = MockScenario.fromId(scenario).id
            prefs.edit().putString(KEY_SCENARIO, known).apply()
            state.update { it.copy(scenario = known) }
        }

        override fun setLatency(latencyMs: Long) {
            require(latencyMs in LATENCY_OPTIONS_MS) { "Latency $latencyMs ms is not one of $LATENCY_OPTIONS_MS" }
            prefs.edit().putLong(KEY_LATENCY, latencyMs).apply()
            state.update { it.copy(latencyMs = latencyMs) }
        }

        override fun setForcedError(error: ForcedError) {
            prefs.edit().putString(KEY_ERROR, error.name).apply()
            state.update { it.copy(forcedError = error) }
        }

        private fun read(): DebugApiSettings =
            DebugApiSettings(
                scenario = MockScenario.fromId(prefs.getString(KEY_SCENARIO, null)).id,
                latencyMs = prefs.getLong(KEY_LATENCY, 0L).takeIf { it in LATENCY_OPTIONS_MS } ?: 0L,
                forcedError =
                    ForcedError.entries.firstOrNull { it.name == prefs.getString(KEY_ERROR, null) } ?: ForcedError.NONE,
            )

        private companion object {
            const val PREFS_NAME = "thelpy_mock_settings"
            const val KEY_SCENARIO = "scenario"
            const val KEY_LATENCY = "latency_ms"
            const val KEY_ERROR = "forced_error"
            val LATENCY_OPTIONS_MS = listOf(0L, 300L, 1_500L)
        }
    }
