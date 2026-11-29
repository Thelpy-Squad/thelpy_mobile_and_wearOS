package pl.thelpy.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.common.ArousalTestEnabled

/**
 * The arousal test flag for the Hilt graph of this module's tests. The app provides it from `BuildConfig` in `:app`
 * (`AppModule`); here it is off, so the Hilt tests run the release behaviour.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object ArousalTestFlagTestModule {
    @Provides
    @ArousalTestEnabled
    fun arousalTestEnabled(): Boolean = false
}
