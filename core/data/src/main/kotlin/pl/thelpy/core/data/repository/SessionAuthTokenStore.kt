package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.network.auth.AuthTokenStore
import pl.thelpy.core.network.auth.SessionEndReason
import java.time.Clock
import javax.inject.Inject
import pl.thelpy.core.datastore.AuthTokens as StoredTokens
import pl.thelpy.core.network.auth.AuthTokens as NetworkTokens

/**
 * The network layer's token storage, backed by the encrypted [SessionStore] (T-024). Tokens leave the phone only in
 * the `Authorization` header.
 */
internal class SessionAuthTokenStore
    @Inject
    constructor(
        private val sessionStore: SessionStore,
        private val sessionExpiry: SessionExpiry,
        private val clock: Clock,
    ) : AuthTokenStore {
        override suspend fun current(): NetworkTokens? =
            sessionStore.session
                .first()
                ?.tokens
                ?.let { NetworkTokens(it.accessToken, it.refreshToken) }

        override suspend fun update(tokens: NetworkTokens) {
            // Refresh is reactive (on 401), so an unknown lifetime is stored as "expires now".
            val expiresAt = clock.instant().plusSeconds(tokens.expiresInSeconds?.toLong() ?: 0L)
            sessionStore.updateTokens(StoredTokens(tokens.accessToken, tokens.refreshToken, expiresAt))
        }

        /**
         * Only the network layer clears tokens, when the server ended the session: refresh rejected (T-045) or the
         * account deleted (D-099). The reason is recorded before the tokens go, so the state never shows SignedOut.
         */
        override suspend fun clear(reason: SessionEndReason) {
            sessionExpiry.markEnded(reason)
            sessionStore.clear()
        }
    }
