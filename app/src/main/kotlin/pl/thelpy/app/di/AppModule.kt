package pl.thelpy.app.di

import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import pl.thelpy.app.BuildConfig
import pl.thelpy.core.common.ArousalTestEnabled
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.network.di.BaseUrl
import java.time.Clock
import java.util.Optional
import javax.inject.Qualifier
import javax.inject.Singleton

/** A [Clock] that replaces the system clock; bound only in debug builds (`DebugClock`, debug menu, T-028). */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
internal annotation class ClockOverride

/** Release builds bind no [ClockOverride], so the app always runs on the system clock. */
@Module
@InstallIn(SingletonComponent::class)
internal interface ClockOverrideModule {
    @BindsOptionalOf
    @ClockOverride
    fun clockOverride(): Clock
}

/** App-wide bindings shared by both flavors. */
@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    /**
     * The only source of "now" (CLAUDE.md "Time"): the system clock, or the debug menu's clock override in debug
     * builds. Tests pass a `TestClock` to constructors directly.
     */
    @Provides
    @Singleton
    fun clock(
        @ClockOverride override: Optional<Clock>,
    ): Clock = override.orElseGet { Clock.system(WARSAW_ZONE) }

    /** Dispatcher bindings for `@IoDispatcher` (CLAUDE.md "Coroutines"); tests inject a `TestDispatcher` directly. */
    @Provides
    @IoDispatcher
    @Suppress("InjectDispatcher") // This is the injection point.
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @DefaultDispatcher
    @Suppress("InjectDispatcher") // This is the injection point.
    fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    /** Backend origin per variant (SPEC §2.2); the mock flavor never reaches it (MockInterceptor answers). */
    @Provides
    @BaseUrl
    fun baseUrl(): String = BuildConfig.BASE_URL

    /** Arousal field test (branch `feat/arousal-test`): on in debug builds only, off in release (`BuildConfig`). */
    @Provides
    @ArousalTestEnabled
    fun arousalTestEnabled(): Boolean = BuildConfig.AROUSAL_TEST
}
