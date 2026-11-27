package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.thelpy.core.network.auth.AuthEvents
import pl.thelpy.core.network.auth.SessionEndReason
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
        private val reason = MutableStateFlow<SessionEndReason?>(null)

        /** Why the server ended the session, `null` while it has not. */
        val ended: StateFlow<SessionEndReason?> = reason.asStateFlow()

        fun markEnded(reason: SessionEndReason) {
            this.reason.value = reason
        }

        /** Fallback for the network layer's event; suspends while collecting. */
        suspend fun followAuthEvents() {
            authEvents.sessionEnded.collect { markEnded(it) }
        }

        fun reset() {
            reason.value = null
        }
    }
