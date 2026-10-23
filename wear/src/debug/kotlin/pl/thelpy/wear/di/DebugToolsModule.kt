package pl.thelpy.wear.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.debug.DebugSampleRates
import pl.thelpy.wear.debug.DebugStatusTools
import pl.thelpy.wear.sensing.SampleCounter
import pl.thelpy.wear.ui.DebugTools

/** Debug: the status screen's debug panel (W-011) and the per-tracker reading counter behind it. */
@Module
@InstallIn(SingletonComponent::class)
internal interface DebugToolsModule {
    @Binds
    fun debugTools(tools: DebugStatusTools): DebugTools

    @Binds
    fun sampleCounter(rates: DebugSampleRates): SampleCounter
}
