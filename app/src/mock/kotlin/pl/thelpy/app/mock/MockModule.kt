package pl.thelpy.app.mock

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.Interceptor
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.app.debug.DebugSensorControls
import pl.thelpy.app.mock.sensors.MockSensorControls
import pl.thelpy.app.mock.sensors.SimulatedSensorSource
import pl.thelpy.core.network.di.AppInterceptors
import pl.thelpy.core.sensors.SensorDataSource

/**
 * Mock flavor: the real Retrofit/OkHttp stack with [MockInterceptor] answering every call, and the simulated watch
 * ([SimulatedSensorSource]) as the sensor source.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface MockModule {
    @Binds
    @IntoSet
    @AppInterceptors
    fun mockInterceptor(impl: MockInterceptor): Interceptor

    @Binds
    fun debugControls(impl: MockSettings): DebugControls

    @Binds
    fun sensorDataSource(impl: SimulatedSensorSource): SensorDataSource

    @Binds
    fun debugSensorControls(impl: MockSensorControls): DebugSensorControls
}
