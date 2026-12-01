package pl.thelpy.app.debug.model

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import pl.thelpy.app.arousal.StoredVerdictsListener

/**
 * Debug-only bindings of the arousal field test's model. The verdict receiver itself is in every build
 * (`ModelVerdictModule`, D-104); debug adds the MODEL survey decision as a [StoredVerdictsListener].
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface DebugModelModule {
    @Binds
    @IntoSet
    fun modelSurvey(impl: ModelSurveyListener): StoredVerdictsListener

    @Binds
    fun modelSettings(impl: DataStoreModelSettingsStore): ModelSettingsStore

    @Binds
    fun surveyPromptPoster(impl: NotifierSurveyPromptPoster): SurveyPromptPoster
}
