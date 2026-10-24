package pl.thelpy.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.data.repository.BaselineShortcut
import pl.thelpy.core.data.repository.DefaultBaselineShortcut
import pl.thelpy.core.data.repository.DefaultLearningPeriodRepository
import pl.thelpy.core.data.repository.LearningPeriodRepository

/** Learning period and baseline schedule (T-066). Local only. */
@Module
@InstallIn(SingletonComponent::class)
internal interface SensingModule {
    @Binds
    fun learningPeriodRepository(impl: DefaultLearningPeriodRepository): LearningPeriodRepository

    @Binds
    fun baselineShortcut(impl: DefaultBaselineShortcut): BaselineShortcut
}
