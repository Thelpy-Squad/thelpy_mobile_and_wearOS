package pl.thelpy.core.network.auth

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Authentication events raised by the network layer. `SessionRepository` (`:core:data`) collects
 * [sessionExpired] and moves the app back to linking.
 */
@Singleton
public class AuthEvents
    @Inject
    constructor() {
        // Conflated: an expiry raised before anyone collects is kept, repeated expiries collapse into one.
        private val expired = Channel<Unit>(Channel.CONFLATED)

        /** Emits when the refresh token was rejected; the stored tokens have already been cleared. */
        public val sessionExpired: Flow<Unit> = expired.receiveAsFlow()

        internal fun notifySessionExpired() {
            expired.trySend(Unit)
        }
    }
