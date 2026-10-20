package pl.thelpy.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.work.WorkManagerDetectionRequester

/** Stress detection after each stored sensor batch runs in `DetectionWorker` with rate limiting (T-063). */
@Module
@InstallIn(SingletonComponent::class)
internal interface DetectionModule {
    @Binds
    fun detectionRequester(impl: WorkManagerDetectionRequester): DetectionRequester
}
