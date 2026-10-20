package pl.thelpy.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import pl.thelpy.app.BuildConfig
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.network.di.BaseUrl
import java.time.Clock
import javax.inject.Singleton

/** App-wide bindings shared by both flavors. */
@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    /** The only source of "now" (CLAUDE.md "Time"); tests replace it with a `TestClock`. */
    @Provides
    @Singleton
    fun clock(): Clock = Clock.system(WARSAW_ZONE)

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
}
