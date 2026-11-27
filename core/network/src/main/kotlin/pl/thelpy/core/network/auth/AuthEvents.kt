package pl.thelpy.core.network.auth

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Authentication events raised by the network layer. `SessionRepository` (`:core:data`) collects
 * [sessionEnded] and moves the app back to linking.
 */
@Singleton
public class AuthEvents
    @Inject
    constructor() {
        // Conflated: an end raised before anyone collects is kept, repeated ones collapse into the latest.
        private val ended = Channel<SessionEndReason>(Channel.CONFLATED)

        /** Emits when the server ended the session; the stored tokens have already been cleared. */
        public val sessionEnded: Flow<SessionEndReason> = ended.receiveAsFlow()

        internal fun notifySessionEnded(reason: SessionEndReason) {
            ended.trySend(reason)
        }
    }
