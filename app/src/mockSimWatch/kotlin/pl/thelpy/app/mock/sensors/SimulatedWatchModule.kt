package pl.thelpy.app.mock.sensors

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.app.debug.DebugSensorControls
import pl.thelpy.core.sensors.SensorDataSource

/**
 * Mock flavor default: the simulated watch ([SimulatedSensorSource]) is the sensor source and the debug menu controls
 * it. `src/mockSimWatch` is part of every mock variant except mockDebug built with `-Pthelpy.realWatch=true`, which
 * gets the real watch from `src/realWatch` instead (D-082).
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface SimulatedWatchModule {
    @Binds
    fun sensorDataSource(impl: SimulatedSensorSource): SensorDataSource

    @Binds
    fun debugSensorControls(impl: MockSensorControls): DebugSensorControls
}
