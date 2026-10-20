package pl.thelpy.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sensing.InlineDetectionRequester

/** Stress detection after each stored sensor batch (T-035a); T-063 replaces the inline run with `DetectionWorker`. */
@Module
@InstallIn(SingletonComponent::class)
internal interface DetectionModule {
    @Binds
    fun detectionRequester(impl: InlineDetectionRequester): DetectionRequester
}
