package pl.thelpy.core.network.auth

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import pl.thelpy.core.network.di.RefreshApi
import pl.thelpy.core.network.error.ProblemCode
import pl.thelpy.core.network.error.problemCodeOf
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.model.TokenRefreshRequest
import java.io.IOException
import javax.inject.Inject

/**
 * Answers a `401` on an authenticated endpoint by refreshing the token pair once and retrying the request.
 *
 * It is the outermost *application interceptor* rather than an OkHttp `Authenticator`: an authenticator only sees
 * responses that come from the network, so a `401` answered by a flavor interceptor (the mock backend) would never
 * reach it and the session could never expire in the mock flavor (T-045).
 *
 * - Single flight: refreshes are serialized; a request that failed with a token another call has already
 *   replaced is retried with the current token without a second refresh.
 * - The refresh token is rejected (`401 INVALID_REFRESH`, `400`, `403`), or the refreshed access token is
 *   rejected again: tokens are cleared, [AuthEvents.sessionEnded] fires (`EXPIRED`) and the original `401` reaches
 *   the caller (mapped to `AppError.Unauthorized`).
 * - `401 PATIENT_DELETED`: the account is gone, so there is no refresh; tokens are cleared and
 *   [AuthEvents.sessionEnded] fires with `PATIENT_DELETED` (D-099).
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
    ) : Interceptor {
        private val lock = Any()

        override fun intercept(chain: Interceptor.Chain): Response {
            var response = chain.proceed(chain.request())
            if (response.code == HTTP_UNAUTHORIZED && response.isPatientDeleted()) {
                // No refresh: the account is gone (D-099).
                runBlocking { endSession<Unit>(SessionEndReason.PATIENT_DELETED) }
            } else {
                var retries = 0
                while (response.code == HTTP_UNAUTHORIZED && retries < MAX_RETRIES) {
                    val retry = nextRequest(response, alreadyRetried = retries > 0) ?: break
                    response.close()
                    response = chain.proceed(retry)
                    retries++
                }
            }
            return response
        }

        /** The request to send after [response] (a `401`), or `null` to give the `401` to the caller. */
        private fun nextRequest(
            response: Response,
            alreadyRetried: Boolean,
        ): Request? {
            val failed = response.request
            val sentToken = failed.bearerToken()?.takeIf { failed.requiresAuth() } ?: return null
            return synchronized(lock) {
                runBlocking { retryRequest(failed, sentToken, alreadyRetried) }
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
                    refreshApi.refreshToken(TokenRefreshRequest(refreshToken = current.refreshToken))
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

        private suspend fun <T> expireSession(): T? = endSession(SessionEndReason.EXPIRED)

        private suspend fun <T> endSession(reason: SessionEndReason): T? {
            tokenStore.clear(reason)
            events.notifySessionEnded(reason)
            return null
        }

        /** A `401` whose Problem `code` is `PATIENT_DELETED` (on an authenticated request). */
        private fun Response.isPatientDeleted(): Boolean =
            request.requiresAuth() &&
                problemCodeOf(peekBody(PROBLEM_PEEK_BYTES).string()) == ProblemCode.PATIENT_DELETED

        private companion object {
            const val HTTP_UNAUTHORIZED = 401
            const val PROBLEM_PEEK_BYTES = 4_096L

            /** A refresh, plus one retry when another call refreshed in between; then the `401` is final. */
            const val MAX_RETRIES = 3

            /** Refresh token rejected (`401 INVALID_REFRESH`, or a server refusing it as malformed/forbidden). */
            val REJECTED = setOf(400, 401, 403)
        }
    }
