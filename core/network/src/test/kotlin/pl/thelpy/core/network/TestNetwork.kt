package pl.thelpy.core.network

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import pl.thelpy.core.network.auth.AuthEvents
import pl.thelpy.core.network.auth.AuthInterceptor
import pl.thelpy.core.network.auth.AuthTokenStore
import pl.thelpy.core.network.auth.AuthTokens
import pl.thelpy.core.network.auth.TokenAuthenticator
import pl.thelpy.core.network.di.NetworkFactory
import pl.thelpy.core.network.generated.api.AuthApi
import retrofit2.Retrofit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** In-memory [AuthTokenStore] counting writes. */
internal class FakeAuthTokenStore(
    initial: AuthTokens?,
) : AuthTokenStore {
    private val tokens = AtomicReference(initial)
    val updates = AtomicInteger(0)

    val value: AuthTokens? get() = tokens.get()

    override suspend fun current(): AuthTokens? = tokens.get()

    override suspend fun update(tokens: AuthTokens) {
        updates.incrementAndGet()
        this.tokens.set(tokens)
    }

    override suspend fun clear() {
        tokens.set(null)
    }
}

/** The production wiring of [NetworkFactory] against a [MockWebServer]. */
internal class TestNetwork(
    server: MockWebServer,
    val store: FakeAuthTokenStore,
    appInterceptors: List<Interceptor> = emptyList(),
) {
    val events = AuthEvents()
    val retrofit: Retrofit

    init {
        val origin = server.url("/").toString()
        val authless = NetworkFactory.authlessClient(AuthInterceptor(store), appInterceptors)
        val refreshApi =
            NetworkFactory.retrofit(origin, NetworkFactory.refreshClient(authless)).create(AuthApi::class.java)
        val client = NetworkFactory.authenticatedClient(authless, TokenAuthenticator(store, refreshApi, events))
        retrofit = NetworkFactory.retrofit(origin, client)
    }

    inline fun <reified T : Any> api(): T = retrofit.create(T::class.java)
}

internal val TOKENS_1 = AuthTokens(accessToken = "access-1", refreshToken = "refresh-1")

internal fun jsonResponse(
    code: Int,
    body: String,
): MockResponse =
    MockResponse
        .Builder()
        .code(code)
        .addHeader("Content-Type", if (code in 200..299) "application/json" else "application/problem+json")
        .body(body)
        .build()

internal fun problem(
    status: Int,
    code: String,
): MockResponse =
    jsonResponse(
        status,
        """{"type":"about:blank","title":"Error","status":$status,"detail":null,"code":"$code"}""",
    )

internal fun tokenPair(
    access: String,
    refresh: String,
): MockResponse =
    jsonResponse(
        200,
        """{"accessToken":"$access","refreshToken":"$refresh","expiresIn":900,"patientId":"6f1d3c2a-4b5e-4c7d-9a8b-1e2f3a4b5c6d","alias":"P-27"}""",
    )

internal const val EMPTY_TASKS = """{"tasks":[]}"""
