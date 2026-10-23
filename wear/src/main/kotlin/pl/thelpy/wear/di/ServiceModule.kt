package pl.thelpy.wear.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.service.AndroidSensingServiceStarter
import pl.thelpy.wear.service.SensingServiceStarter

/**
 * Collection service bindings (W-009). The trackers (`SensorsModule`) and the permissions they need
 * (`PermissionsModule`) are bound per sensors flavor (src/sim, src/samsung).
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface ServiceModule {
    @Binds
    fun serviceStarter(starter: AndroidSensingServiceStarter): SensingServiceStarter
}
