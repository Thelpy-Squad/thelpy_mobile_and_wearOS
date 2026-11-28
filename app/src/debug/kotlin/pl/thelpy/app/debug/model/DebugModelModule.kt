package pl.thelpy.app.debug.model

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import javax.inject.Singleton

/**
 * Debug-only bindings of the arousal field test's model. [DebugVerdictIngest] is the only binding of
 * [ArousalVerdictReceiver]: release binds none, so the watch's verdict messages are ignored there.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface DebugModelModule {
    @Binds
    fun verdictReceiver(impl: DebugVerdictIngest): ArousalVerdictReceiver

    @Binds
    fun modelSettings(impl: DataStoreModelSettingsStore): ModelSettingsStore

    @Binds
    fun surveyPromptPoster(impl: NotifierSurveyPromptPoster): SurveyPromptPoster
}

/**
 * The scope of the MODEL prompt decisions. One for the app, so a decision outlives the listener call that started it;
 * a separate object because Dagger takes `@Provides` from objects, as `DataProvidesModule` does.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object DebugModelScopeModule {
    @Provides
    @Singleton
    @ModelScope
    fun modelScope(
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ): CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
}
