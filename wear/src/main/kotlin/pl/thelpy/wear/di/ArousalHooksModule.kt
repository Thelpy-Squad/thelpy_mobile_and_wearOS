package pl.thelpy.wear.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.service.WatchDataEraser

/**
 * Arousal field test (D-099): the three hooks of the debug-only on-watch model, declared as possibly empty sets. Only
 * the debug source set contributes to them (`ArousalModelModule`); release builds bind nothing, so the sets are empty
 * there (checked by `ReleaseArousalTest`) and main code behaves exactly as without the hooks.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface ArousalHooksModule {
    @Multibinds
    fun rawReadingListeners(): Set<RawReadingListener>

    @Multibinds
    fun watchDataErasers(): Set<WatchDataEraser>

    @Multibinds
    fun ackRoutes(): Set<AckRoute>
}
