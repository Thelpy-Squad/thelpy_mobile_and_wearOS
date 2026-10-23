package pl.thelpy.wear.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.link.DataLayerSender
import pl.thelpy.wear.link.MessageSender

/** The real Data Layer link. The send interval is bound per build type (src/debug, src/release). */
@Module
@InstallIn(SingletonComponent::class)
internal interface LinkModule {
    @Binds
    fun messageSender(sender: DataLayerSender): MessageSender
}
