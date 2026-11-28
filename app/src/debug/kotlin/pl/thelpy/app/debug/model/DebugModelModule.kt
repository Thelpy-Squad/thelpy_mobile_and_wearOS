package pl.thelpy.app.debug.model

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.sensors.ArousalVerdictReceiver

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
