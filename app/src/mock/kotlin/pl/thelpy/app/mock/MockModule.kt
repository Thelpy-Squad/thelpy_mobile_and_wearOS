package pl.thelpy.app.mock

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.Interceptor
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.core.network.di.AppInterceptors

/**
 * Mock flavor: the real Retrofit/OkHttp stack with [MockInterceptor] answering every call. The watch is bound per
 * variant: the simulated one in `src/mockSimWatch` (default), the real one in `src/realWatch` for mockDebug with
 * `-Pthelpy.realWatch=true` (D-082).
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface MockModule {
    @Binds
    @IntoSet
    @AppInterceptors
    fun mockInterceptor(impl: MockInterceptor): Interceptor

    @Binds
    fun debugControls(impl: MockSettings): DebugControls
}
