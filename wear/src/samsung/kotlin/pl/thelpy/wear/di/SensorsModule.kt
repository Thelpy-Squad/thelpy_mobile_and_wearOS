package pl.thelpy.wear.di

import android.content.Context
import android.os.Build
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import pl.thelpy.wear.sensing.AndroidSensorBackend
import pl.thelpy.wear.sensing.CombinedSensorTrackers
import pl.thelpy.wear.sensing.ManagedTrackers
import pl.thelpy.wear.sensing.SamsungTrackerBackend
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.sensing.TrackerKind
import pl.thelpy.wear.service.PlatformSensingPermissions
import pl.thelpy.wear.service.SamsungPermissions
import pl.thelpy.wear.service.SensingPermissions
import java.time.Clock
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Samsung flavor: the real trackers through the Samsung Health Sensor SDK, on the main thread (W-010), and beside them
 * the Android sensors the on-watch model needs (D-104), in their own [ManagedTrackers]: if the SDK refuses (developer
 * mode off), the Android part still runs.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object SensorsModule {
    @Provides
    @Singleton
    fun sensorTrackers(
        backend: SamsungTrackerBackend,
        androidBackend: Provider<AndroidSensorBackend>,
        clock: Clock,
        @ApplicationScope scope: CoroutineScope,
    ): SensorTrackers =
        CombinedSensorTrackers(
            listOf(
                ManagedTrackers(backend, clock, Dispatchers.Main) to
                    setOf(
                        TrackerKind.HEART_RATE,
                        TrackerKind.EDA,
                        TrackerKind.ACCELEROMETER,
                        TrackerKind.PPG,
                    ),
                ManagedTrackers(
                    androidBackend.get(),
                    clock,
                    Dispatchers.Main,
                    unwatched = setOf(TrackerKind.LIGHT, TrackerKind.STEP_COUNTER),
                ) to
                    setOf(
                        TrackerKind.ANDROID_ACCELEROMETER,
                        TrackerKind.GYROSCOPE,
                        TrackerKind.GRAVITY,
                        TrackerKind.PRESSURE,
                        TrackerKind.LIGHT,
                        TrackerKind.STEP_COUNTER,
                        TrackerKind.HEART_RATE_ANDROID,
                        TrackerKind.PPG_RAW,
                    ),
            ),
            scope,
        )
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
