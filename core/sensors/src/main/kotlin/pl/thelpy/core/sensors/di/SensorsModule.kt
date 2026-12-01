package pl.thelpy.core.sensors.di

import android.content.Context
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import pl.thelpy.core.sensors.RawFileSink
import pl.thelpy.core.sensors.SensorBatchSink
import pl.thelpy.core.sensors.wear.GmsWatchLink
import pl.thelpy.core.sensors.wear.WearSensorSource
import java.util.Optional
import javax.inject.Singleton

/**
 * Provides [WearSensorSource]. It becomes the app's `SensorDataSource` only where `:app/src/remote` binds it; elsewhere
 * nothing requests it and no Data Layer client is ever created. Needs `SensorBatchSink` and `RawFileSink`
 * (`:core:data`) and the `@DefaultDispatcher` (`:app`); the optional [ArousalVerdictReceiver] is bound only by debug.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object SensorsModule {
    @Provides
    @Singleton
    fun wearSensorSource(
        @ApplicationContext context: Context,
        sink: SensorBatchSink,
        rawSink: RawFileSink,
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
        verdictReceiver: Optional<ArousalVerdictReceiver>,
    ): WearSensorSource {
        val link = GmsWatchLink(context)
        // Lives as long as the app (the connection StateFlow is shared while observed).
        return WearSensorSource(
            sink,
            rawSink,
            link,
            link,
            CoroutineScope(SupervisorJob() + dispatcher),
            verdictReceiver.orElse(null),
        )
    }
}

/** Arousal field test: the verdict receiver is optional; only `:app/src/debug` binds one (release: none). */
@Module
@InstallIn(SingletonComponent::class)
internal interface ArousalVerdictReceiverModule {
    @BindsOptionalOf
    fun arousalVerdictReceiver(): ArousalVerdictReceiver
}
