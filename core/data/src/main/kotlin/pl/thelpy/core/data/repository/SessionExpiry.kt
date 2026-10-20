package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.core.network.auth.AuthEvents
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory "the server rejected the session" flag (T-045), shared by [SessionAuthTokenStore] and
 * [DefaultSessionRepository]. It is raised *before* the tokens are cleared, so [SessionRepository.state] goes
 * straight from `Linked` to `Expired` and never passes through `SignedOut` (which would send the app to P01 instead
 * of P03 with the explanation). Not persisted: after a restart an expired phone is simply signed out.
 */
@Singleton
internal class SessionExpiry
    @Inject
    constructor(
        private val authEvents: AuthEvents,
    ) {
        private val flag = MutableStateFlow(false)

        val expired: StateFlow<Boolean> = flag.asStateFlow()

        fun markExpired() {
            flag.value = true
        }

        /** Fallback for the network layer's expiry event; suspends while collecting. */
        suspend fun followAuthEvents() {
            authEvents.sessionExpired.collect { markExpired() }
        }

        fun reset() {
            flag.value = false
        }
    }
