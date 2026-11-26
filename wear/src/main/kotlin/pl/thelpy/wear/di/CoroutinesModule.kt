package pl.thelpy.wear.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.IoDispatcher
import javax.inject.Qualifier
import javax.inject.Singleton

/** Scope of work that outlives one component callback (the boot receiver's restore). Never `GlobalScope`. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
internal annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
internal object CoroutinesModule {
    @Suppress("InjectDispatcher") // This is the injection point.
    @Provides
    @DefaultDispatcher
    fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    /** Arousal test: raw file writes and the Data Layer channel copy run here. */
    @Suppress("InjectDispatcher") // This is the injection point.
    @Provides
    @IoDispatcher
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ): CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
}
