package pl.thelpy.app.remote

import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.sensors.SensorDataSource
import pl.thelpy.core.sensors.wear.WearSensorSource
import pl.thelpy.core.sensors.wear.WearSensorSourceEntryPoint

/**
 * Remote flavor: watch data comes from the Galaxy Watch over the Wearable Data Layer (T-062). Only this flavor has the
 * phone `applicationId` `pl.thelpy.app` the team's `:wear` app pairs with (SPEC §10.1, BLOCKERS B-002). The listener
 * service is declared in `src/remote/AndroidManifest.xml`.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface WearModule {
    @Binds
    fun sensorDataSource(impl: WearSensorSource): SensorDataSource
}

/** Lets `WearSensorListenerService` (in `:core:sensors`, not a Hilt entry point) get the source. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface RemoteWearEntryPoint : WearSensorSourceEntryPoint
