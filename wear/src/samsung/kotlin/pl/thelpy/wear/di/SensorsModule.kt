package pl.thelpy.wear.di

import android.content.Context
import android.os.Build
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import pl.thelpy.wear.sensing.ManagedTrackers
import pl.thelpy.wear.sensing.SamsungTrackerBackend
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.service.PlatformSensingPermissions
import pl.thelpy.wear.service.SamsungPermissions
import pl.thelpy.wear.service.SensingPermissions
import java.time.Clock
import javax.inject.Singleton

/** Samsung flavor: the real trackers through the Samsung Health Sensor SDK, on the main thread (W-010). */
@Module
@InstallIn(SingletonComponent::class)
internal object SensorsModule {
    @Provides
    @Singleton
    fun sensorTrackers(
        backend: SamsungTrackerBackend,
        clock: Clock,
    ): SensorTrackers = ManagedTrackers(backend, clock, Dispatchers.Main)
}

/** Samsung flavor: the sensor permissions of this API level ([SamsungPermissions]). */
@Module
@InstallIn(SingletonComponent::class)
internal object PermissionsModule {
    @Provides
    @Singleton
    fun sensingPermissions(
        @ApplicationContext context: Context,
    ): SensingPermissions =
        PlatformSensingPermissions(
            context,
            requested = SamsungPermissions.requested(Build.VERSION.SDK_INT),
            required = SamsungPermissions.required(Build.VERSION.SDK_INT),
        )
}
