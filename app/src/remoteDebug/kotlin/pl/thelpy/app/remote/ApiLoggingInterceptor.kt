package pl.thelpy.app.remote

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import pl.thelpy.core.network.di.AppInterceptors
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject
import kotlin.time.TimeSource

/**
 * remoteDebug only (D-098): writes every call to the real backend to Logcat, tag [TAG] (`adb logcat -s ThelpyApi`),
 * through the debug Timber tree. Runs after the auth interceptor, so it shows the final request, refreshes and
 * retries included. Secrets are masked by [ApiLogFormat]. Mock and release builds do not contain this class.
 */
internal class ApiLoggingInterceptor
    @Inject
    constructor() : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val method = request.method
            val url = request.url.toString()
            Timber.tag(TAG).i(ApiLogFormat.request(method, url, request.headers.toList(), request.bodyText()))
            val started = TimeSource.Monotonic.markNow()
            val response =
                try {
                    chain.proceed(request)
                } catch (e: IOException) {
                    Timber.tag(TAG).w(ApiLogFormat.failure(method, url, started.elapsedNow().inWholeMilliseconds, e))
                    throw e
                }
            val entry =
                ApiLogFormat.response(
                    code = response.code,
                    method = method,
                    url = url,
                    tookMs = started.elapsedNow().inWholeMilliseconds,
                    body = response.peekBody(MAX_PEEK_BYTES).string(),
                )
            if (response.isSuccessful) Timber.tag(TAG).i(entry) else Timber.tag(TAG).w(entry)
            return response
        }

        private fun Request.bodyText(): String? =
            body?.let {
                if (it.isDuplex() ||
                    it.isOneShot()
                ) {
                    "(body not logged: one-shot)"
                } else {
                    Buffer().also(it::writeTo).readUtf8()
                }
            }

        internal companion object {
            const val TAG: String = "ThelpyApi"
            private const val MAX_PEEK_BYTES = 64L * 1024
        }
    }

/** Adds [ApiLoggingInterceptor] to the client's flavor interceptors in remoteDebug. */
@Module
@InstallIn(SingletonComponent::class)
internal interface RemoteDebugModule {
    @Binds
    @IntoSet
    @AppInterceptors
    fun apiLogging(impl: ApiLoggingInterceptor): Interceptor
}
