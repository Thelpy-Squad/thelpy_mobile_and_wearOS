package pl.thelpy.wear.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.sensing.SampleCounter

/** Release: readings are not counted (the samples/min panel exists only in debug builds). */
@Module
@InstallIn(SingletonComponent::class)
internal object SampleCounterModule {
    @Provides
    fun sampleCounter(): SampleCounter = SampleCounter {}
}
