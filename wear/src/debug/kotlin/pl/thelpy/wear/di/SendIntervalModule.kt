package pl.thelpy.wear.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.debug.DebugSendInterval
import pl.thelpy.wear.link.SendIntervalSource

/** Debug: the send interval honours the debug override (`DebugSendInterval`). */
@Module
@InstallIn(SingletonComponent::class)
internal interface SendIntervalModule {
    @Binds
    fun sendInterval(source: DebugSendInterval): SendIntervalSource
}
