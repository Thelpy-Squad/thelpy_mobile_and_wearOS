package pl.thelpy.wear.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.service.WatchDataEraser

/**
 * The three hooks of the on-watch model (D-104), declared as multibindings: `ArousalModelModule` contributes the
 * runner, its eraser and the verdict ack route in every build (checked by `ReleaseArousalTest`).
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
