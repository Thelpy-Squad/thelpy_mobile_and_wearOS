package pl.thelpy.wear.di

import android.Manifest
import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.sensing.SimTrackers
import pl.thelpy.wear.service.PlatformSensingPermissions
import pl.thelpy.wear.service.SensingPermissions
import java.time.Clock
import javax.inject.Singleton

/** Sim flavor: synthetic trackers, no Samsung SDK (W-009). */
@Module
@InstallIn(SingletonComponent::class)
internal object SensorsModule {
    @Provides
    @Singleton
    fun sensorTrackers(clock: Clock): SensorTrackers = SimTrackers(clock, SimTrackers.DEFAULT_SEED)
}

/**
 * Sim flavor: no sensor is read, but a foreground service of type `health` still needs a granted health or activity
 * permission on API 34+, so the sim asks for ACTIVITY_RECOGNITION only (the smallest of the allowed ones).
 */
@Module
@InstallIn(SingletonComponent::class)
internal object PermissionsModule {
    @Provides
    @Singleton
    fun sensingPermissions(
        @ApplicationContext context: Context,
    ): SensingPermissions =
        listOf(Manifest.permission.ACTIVITY_RECOGNITION).let { permissions ->
            PlatformSensingPermissions(context, requested = permissions, required = permissions)
        }
}
