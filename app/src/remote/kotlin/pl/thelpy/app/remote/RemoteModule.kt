package pl.thelpy.app.remote

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.app.debug.DebugApiSettings
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.app.debug.ForcedError
import javax.inject.Inject

/** The remote backend has nothing the debug menu could switch. */
internal class NoOpDebugControls
    @Inject
    constructor() : DebugControls {
        override val available: Boolean = false
        override val scenarios: List<String> = emptyList()
        override val latencyOptionsMs: List<Long> = emptyList()
        override val settings: StateFlow<DebugApiSettings> =
            MutableStateFlow(DebugApiSettings(scenario = "", latencyMs = 0, forcedError = ForcedError.NONE))
                .asStateFlow()

        override fun setScenario(scenario: String): Unit = Unit

        override fun setLatency(latencyMs: Long): Unit = Unit

        override fun setForcedError(error: ForcedError): Unit = Unit
    }

/**
 * Remote flavor: the real client from `:core:network`, requests go to `BuildConfig.BASE_URL`. remoteDebug adds
 * `ApiLoggingInterceptor` (D-098); release contributes no `@AppInterceptors`. The real watch (sensor source, no-op
 * simulator controls) is bound in `src/realWatch` (`WearModule`, D-082).
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface RemoteModule {
    @Binds
    fun debugControls(impl: NoOpDebugControls): DebugControls
}
