package pl.thelpy.app.watch

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.app.debug.DebugSensorControls
import pl.thelpy.app.debug.SensorSimulationState
import pl.thelpy.core.data.sensing.MomentDetector
import pl.thelpy.core.sensors.SensorDataSource
import pl.thelpy.core.sensors.wear.WearSensorSource
import pl.thelpy.core.sensors.wear.WearSensorSourceEntryPoint
import javax.inject.Inject

/** The real watch (T-062): there is no simulator to control, the debug menu hides its watch section. */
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
 * Watch data comes from the Galaxy Watch over the Wearable Data Layer (T-062). `src/realWatch` is part of the remote
 * flavor and, with `-Pthelpy.realWatch=true`, of mockDebug (D-082): the variants with the phone `applicationId`
 * `pl.thelpy.app` the `:wear` app pairs with (SPEC §10.1). The listener service is declared in
 * `src/realWatch/AndroidManifest.xml`, the `thelpy_phone` capability in `src/realWatch/res/values/wear.xml`.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface WearModule {
    @Binds
    fun sensorDataSource(impl: WearSensorSource): SensorDataSource

    @Binds
    fun debugSensorControls(impl: NoOpDebugSensorControls): DebugSensorControls
}

/**
 * With the real watch the on-watch arousal model creates the moments and the threshold detector stays idle (D-104).
 * The simulator (`src/mockSimWatch`) binds nothing and keeps the threshold detector.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object WearDetectorModule {
    @Provides
    fun momentDetector(): MomentDetector = MomentDetector.MODEL
}

/** Lets `WearSensorListenerService` (in `:core:sensors`, not a Hilt entry point) get the source. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WearEntryPoint : WearSensorSourceEntryPoint
