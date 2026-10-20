package pl.thelpy.core.testing.di

import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import pl.thelpy.core.data.di.WorkManagerModule
import javax.inject.Singleton

/**
 * Hilt tests on the JVM: a test [WorkManager] (`WorkManagerTestInitHelper`, synchronous executor) with the Hilt
 * worker factory instead of the app-initialized one (T-027). Constraints and delays are controlled by the test
 * driver (`WorkManagerTestInitHelper.getTestDriver`), so nothing runs unless a test asks for it.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [WorkManagerModule::class])
public object TestWorkManagerModule {
    @Provides
    @Singleton
    public fun workManager(
        @ApplicationContext context: Context,
        workerFactory: HiltWorkerFactory,
    ): WorkManager {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration
                .Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(workerFactory)
                .build(),
        )
        return WorkManager.getInstance(context)
    }
}
