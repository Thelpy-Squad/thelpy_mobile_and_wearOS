package pl.thelpy.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.common.WARSAW_ZONE
import java.time.Clock
import javax.inject.Qualifier

/**
 * The phone's real clock, whatever the debug menu's clock offset says (arousal field test). Only the checks that
 * compare a watch verdict with the phone's time use it: the store's clock-ahead rule and the MODEL prompt's freshness.
 * Everything else reads the app clock (`Clock`), which the debug build shifts.
 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
public annotation class SystemClock

/** Binds [SystemClock] to the system clock. Inert in release: only the arousal test's checks inject it. */
@Module
@InstallIn(SingletonComponent::class)
internal object SystemClockModule {
    @Provides
    @SystemClock
    fun systemClock(): Clock = Clock.system(WARSAW_ZONE)
}
