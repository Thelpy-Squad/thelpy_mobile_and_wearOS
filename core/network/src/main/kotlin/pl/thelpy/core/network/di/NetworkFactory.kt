package pl.thelpy.core.network.di

import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.auth.AuthInterceptor
import pl.thelpy.core.network.auth.TokenAuthenticator
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Hand-built HTTP stack (the generated `ApiClient` is not used, see `.openapi-generator-ignore`). Shared by
 * [NetworkModule] and the tests so both exercise the same wiring. The core stack has no logging (SPEC §12); only
 * remoteDebug adds one (D-098).
 */
internal object NetworkFactory {
    /** Contract base path: the backend serves its paths from the root (`servers: - url: /`, D-096). */
    const val API_BASE_PATH: String = ""

    private const val CONNECT_TIMEOUT_S = 15L
    private const val IO_TIMEOUT_S = 30L

    fun apiBaseUrl(origin: String): String = origin.trimEnd('/') + "/" + API_BASE_PATH

    /** Auth header + flavor interceptors, no authenticator. */
    fun authlessClient(
        authInterceptor: AuthInterceptor,
        appInterceptors: Collection<Interceptor>,
    ): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(IO_TIMEOUT_S, TimeUnit.SECONDS)
            .writeTimeout(IO_TIMEOUT_S, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .apply { appInterceptors.forEach(::addInterceptor) }
            .build()

    /**
     * The client every API call uses: [authlessClient] plus the single-flight token refresh, as the first application
     * interceptor so it also sees `401`s produced by flavor interceptors (mock backend).
     */
    fun authenticatedClient(
        authless: OkHttpClient,
        authenticator: TokenAuthenticator,
    ): OkHttpClient = authless.newBuilder().apply { interceptors().add(0, authenticator) }.build()

    /** For the refresh call made from inside the authenticator: own dispatcher, no authenticator. */
    fun refreshClient(authless: OkHttpClient): OkHttpClient = authless.newBuilder().dispatcher(Dispatcher()).build()

    fun retrofit(
        origin: String,
        client: OkHttpClient,
    ): Retrofit =
        Retrofit
            .Builder()
            .baseUrl(apiBaseUrl(origin))
            .client(client)
            .addConverterFactory(NetworkJson.production.asConverterFactory("application/json".toMediaType()))
            .build()
}
