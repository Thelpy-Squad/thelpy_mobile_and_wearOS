package pl.thelpy.core.network.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import pl.thelpy.core.network.di.RefreshApi
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.model.RefreshRequest
import java.io.IOException
import javax.inject.Inject

/**
 * Answers a `401` on an authenticated endpoint by refreshing the token pair once and retrying the request.
 *
 * - Single flight: refreshes are serialized; a request that failed with a token another call has already
 *   replaced is retried with the current token without a second refresh.
 * - The refresh token is rejected (`401 INVALID_REFRESH`, `400`, `403`), or the refreshed access token is
 *   rejected again: tokens are cleared, [AuthEvents.sessionExpired] fires and the original `401` reaches the caller
 *   (mapped to `AppError.Unauthorized`).
 * - The refresh cannot be completed (I/O error, `429`, `5xx`, malformed body): the call fails with an [IOException]
 *   (mapped to `AppError.Network`); the session stays, a later call refreshes again.
 *
 * [refreshApi] runs on its own OkHttp dispatcher, so blocking here can never starve the dispatcher that waits
 * for this authenticator.
 */
internal class TokenAuthenticator
    @Inject
    constructor(
        private val tokenStore: AuthTokenStore,
        @param:RefreshApi private val refreshApi: AuthApi,
        private val events: AuthEvents,
    ) : Authenticator {
        private val lock = Any()

        override fun authenticate(
            route: Route?,
            response: Response,
        ): Request? {
            val failed = response.request
            val sentToken = failed.bearerToken()?.takeIf { failed.requiresAuth() } ?: return null
            return synchronized(lock) {
                runBlocking { retryRequest(failed, sentToken, alreadyRetried = response.priorResponse != null) }
            }
        }

        private suspend fun retryRequest(
            failed: Request,
            sentToken: String,
            alreadyRetried: Boolean,
        ): Request? {
            val current = tokenStore.current() ?: return null
            return when {
                // Another call refreshed while this one was in flight.
                current.accessToken != sentToken -> failed.withBearer(current.accessToken)

                // The freshly refreshed token was rejected as well.
                alreadyRetried -> expireSession()

                else -> refresh(current)?.let { failed.withBearer(it.accessToken) }
            }
        }

        /** New tokens, or `null` when the session has expired. Throws [IOException] when the refresh failed. */
        private suspend fun refresh(current: AuthTokens): AuthTokens? {
            val response =
                try {
                    refreshApi.refreshToken(RefreshRequest(refreshToken = current.refreshToken))
                } catch (e: IllegalArgumentException) {
                    // Malformed body (SerializationException). OkHttp crashes its dispatcher on non-IO exceptions.
                    throw IOException("Token refresh returned an unreadable body", e)
                }
            val body = response.body()
            return when {
                response.isSuccessful && body != null -> {
                    AuthTokens(body.accessToken, body.refreshToken, expiresInSeconds = body.expiresIn)
                        .also { tokenStore.update(it) }
                }

                response.code() in REJECTED -> {
                    expireSession()
                }

                else -> {
                    throw IOException("Token refresh failed with HTTP ${response.code()}")
                }
            }
        }

        private suspend fun <T> expireSession(): T? {
            tokenStore.clear()
            events.notifySessionExpired()
            return null
        }

        private companion object {
            /** Refresh token rejected (`401 INVALID_REFRESH`, or a server refusing it as malformed/forbidden). */
            val REJECTED = setOf(400, 401, 403)
        }
    }
