package pl.thelpy.core.data.di

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.data.sensing.DetectionOrchestrator
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.data.sensing.ModelMoments
import pl.thelpy.core.data.sensing.MomentDetector
import pl.thelpy.core.data.work.WorkManagerDetectionRequester

/** Stress detection after each stored sensor batch runs in `DetectionWorker` with rate limiting (T-063). */
@Module
@InstallIn(SingletonComponent::class)
internal interface DetectionModule {
    @Binds
    fun detectionRequester(impl: WorkManagerDetectionRequester): DetectionRequester

    /** Bound by `:app` per watch source (D-104); absent means the threshold detector. */
    @BindsOptionalOf
    fun momentDetector(): MomentDetector

    @Binds
    fun modelMoments(impl: DetectionOrchestrator): ModelMoments
}
