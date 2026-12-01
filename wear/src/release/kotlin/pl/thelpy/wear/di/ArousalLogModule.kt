package pl.thelpy.wear.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.arousal.ArousalLog

/** Release builds: the on-watch model logs nothing (CLAUDE.md: no sensor values in release logs, D-104). */
@Module
@InstallIn(SingletonComponent::class)
internal object ArousalLogModule {
    @Provides
    fun log(): ArousalLog = ArousalLog { }
}
