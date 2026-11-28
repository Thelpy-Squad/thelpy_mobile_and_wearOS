package pl.thelpy.wear.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import pl.thelpy.wear.arousal.AndroidArousalLog
import pl.thelpy.wear.arousal.ArousalDirectory
import pl.thelpy.wear.arousal.ArousalLog
import pl.thelpy.wear.arousal.ArousalModelSource
import pl.thelpy.wear.arousal.ArousalRunner
import pl.thelpy.wear.arousal.AssetArousalModelSource
import pl.thelpy.wear.arousal.VerdictAckRoute
import pl.thelpy.wear.arousal.VerdictOutbox
import pl.thelpy.wear.arousal.VerdictQueue
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.service.WatchDataEraser
import java.io.File
import javax.inject.Singleton

/**
 * Debug builds only (arousal field test, D-099): the on-watch model's files in `filesDir/arousal-model/`. Release has
 * no such module, so the main hooks (`ArousalHooksModule`) stay empty there.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object ArousalModelModule {
    @Provides
    @Singleton
    fun arousalDirectory(
        @ApplicationContext context: Context,
    ): ArousalDirectory = ArousalDirectory(File(context.filesDir, DIRECTORY))

    private const val DIRECTORY = "arousal-model"
}

/**
 * Debug builds only: the model runner hears every reading and is erased by "Usuń dane z zegarka"; the verdict outbox
 * takes the verdicts and its ack route the phone's acks.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface ArousalModelBindings {
    @Binds
    @IntoSet
    fun runnerHearsReadings(runner: ArousalRunner): RawReadingListener

    @Binds
    @IntoSet
    fun runnerIsErased(runner: ArousalRunner): WatchDataEraser

    @Binds
    @IntoSet
    fun verdictAcks(route: VerdictAckRoute): AckRoute

    @Binds
    fun verdictQueue(outbox: VerdictOutbox): VerdictQueue

    @Binds
    fun modelSource(source: AssetArousalModelSource): ArousalModelSource

    @Binds
    fun log(log: AndroidArousalLog): ArousalLog
}
