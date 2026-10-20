package pl.thelpy.app.remote

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.app.debug.DebugApiSettings
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.app.debug.DebugSensorControls
import pl.thelpy.app.debug.ForcedError
import pl.thelpy.app.debug.SensorSimulationState
import javax.inject.Inject

/** The remote backend has nothing the debug menu could switch. */
internal class NoOpDebugControls
    @Inject
    constructor() : DebugControls {
        override val available: Boolean = false
        override val scenarios: List<String> = emptyList()
        override val latencyOptionsMs: List<Long> = emptyList()
        override val settings: StateFlow<DebugApiSettings> =
            MutableStateFlow(DebugApiSettings(scenario = "", latencyMs = 0, forcedError = ForcedError.NONE))
                .asStateFlow()

        override fun setScenario(scenario: String): Unit = Unit

        override fun setLatency(latencyMs: Long): Unit = Unit

        override fun setForcedError(error: ForcedError): Unit = Unit
    }

/** The remote flavor talks to the real watch (T-062); there is no simulator to control. */
internal class NoOpDebugSensorControls
    @Inject
    constructor() : DebugSensorControls {
        override val available: Boolean = false
        override val scenarios: List<String> = emptyList()
        override val simulation: StateFlow<SensorSimulationState> =
            MutableStateFlow<SensorSimulationState>(SensorSimulationState.Idle).asStateFlow()
        override val watchConnected: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

        override fun play(scenario: String): Unit = Unit

        override fun stop(): Unit = Unit

        override fun setWatchConnected(connected: Boolean): Unit = Unit
    }

/**
 * Remote flavor: the real client from `:core:network` (no `@AppInterceptors` contributed, requests go to
 * `BuildConfig.BASE_URL`).
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface RemoteModule {
    @Binds
    fun debugControls(impl: NoOpDebugControls): DebugControls

    @Binds
    fun debugSensorControls(impl: NoOpDebugSensorControls): DebugSensorControls
}
