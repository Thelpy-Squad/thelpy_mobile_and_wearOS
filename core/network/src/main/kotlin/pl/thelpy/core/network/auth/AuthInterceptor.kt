package pl.thelpy.core.network.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import javax.inject.Inject

internal const val AUTHORIZATION = "Authorization"

/** Paths that the contract declares with `security: []`. */
private val UNAUTHENTICATED_PATHS = listOf("/patient/link", "/patient/token/refresh", "/helplines")

/** `true` unless the contract marks the endpoint as unauthenticated (link, token refresh, helplines). */
internal fun Request.requiresAuth(): Boolean {
    val path = url.encodedPath.trimEnd('/')
    return UNAUTHENTICATED_PATHS.none { path.endsWith(it) }
}

internal fun Request.withBearer(accessToken: String): Request =
    newBuilder().header(AUTHORIZATION, "Bearer $accessToken").build()

/** The access token sent with this request, `null` if none. */
internal fun Request.bearerToken(): String? = header(AUTHORIZATION)?.removePrefix("Bearer ")

/**
 * Adds `Authorization: Bearer <access>` to every authenticated endpoint. Requests that already carry the header
 * (retries built by [TokenAuthenticator]) are left untouched. Runs on OkHttp threads, so blocking on the store is
 * acceptable.
 */
internal class AuthInterceptor
    @Inject
    constructor(
        private val tokenStore: AuthTokenStore,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (!request.requiresAuth() || request.header(AUTHORIZATION) != null) {
                return chain.proceed(request)
            }
            val accessToken = runBlocking { tokenStore.current() }?.accessToken
            return chain.proceed(if (accessToken == null) request else request.withBearer(accessToken))
        }
    }
