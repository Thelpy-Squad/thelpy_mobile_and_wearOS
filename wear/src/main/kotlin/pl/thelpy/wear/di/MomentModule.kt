package pl.thelpy.wear.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.moment.DefaultMarkMoment
import pl.thelpy.wear.moment.Haptics
import pl.thelpy.wear.moment.MarkMoment
import pl.thelpy.wear.moment.VibratorHaptics

/** "Oznacz moment" (W-008): the use case for the tile activity and the in-app button (W-011). */
@Module
@InstallIn(SingletonComponent::class)
internal interface MomentModule {
    @Binds
    fun markMoment(markMoment: DefaultMarkMoment): MarkMoment
}

/** The real vibrator; replaced by a fake in Robolectric tests. */
@Module
@InstallIn(SingletonComponent::class)
internal interface HapticsModule {
    @Binds
    fun haptics(haptics: VibratorHaptics): Haptics
}
