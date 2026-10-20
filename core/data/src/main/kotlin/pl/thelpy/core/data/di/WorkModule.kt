package pl.thelpy.core.data.di

import android.content.Context
import androidx.work.WorkManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import pl.thelpy.core.data.repository.LocalDataEraser
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.data.work.WorkManagerScheduler
import pl.thelpy.core.data.work.WorkScheduler

/**
 * Provides the production [WorkManager] (initialized on demand with `ThelpyApplication`'s `Configuration.Provider`).
 * Its own module (public) so Robolectric tests replace exactly this binding: `TestWorkManagerModule` in
 * `:core:testing` is `@TestInstallIn(replaces = [WorkManagerModule::class])`.
 */
@Module
@InstallIn(SingletonComponent::class)
public object WorkManagerModule {
    @Provides
    public fun workManager(
        @ApplicationContext context: Context,
    ): WorkManager = WorkManager.getInstance(context)
}

@Module
@InstallIn(SingletonComponent::class)
internal interface WorkBindingsModule {
    @Binds
    fun workScheduler(impl: WorkManagerScheduler): WorkScheduler

    /** Every outbox write schedules `SyncWorker`. */
    @Binds
    fun syncRequester(impl: WorkManagerScheduler): SyncRequester

    /** Delete-all cancels the scheduled work. */
    @Binds
    @IntoSet
    fun workEraser(impl: WorkManagerScheduler): LocalDataEraser
}
