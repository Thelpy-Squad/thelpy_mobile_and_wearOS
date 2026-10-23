package pl.thelpy.wear.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.link.FixedSendInterval
import pl.thelpy.wear.link.SendIntervalSource

/** Release: the send interval is always `WearConfig.sendInterval` (5 min); no override exists in this build. */
@Module
@InstallIn(SingletonComponent::class)
internal interface SendIntervalModule {
    @Binds
    fun sendInterval(source: FixedSendInterval): SendIntervalSource
}
