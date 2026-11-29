package pl.thelpy.core.data.sync

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.network.auth.AuthTokenStore
import pl.thelpy.core.network.auth.SessionEndReason
import pl.thelpy.core.network.generated.model.PatientEventPayload
import pl.thelpy.core.network.generated.model.PatientEventType
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Keeps the cached config, sessions and tasks in step with the therapist's changes while the app is visible
 * (D-099): listens to the backend's `/patient/events` stream and refetches what an event names. Nothing is sent
 * but the request that opens the stream.
 */
public interface LiveUpdates {
    /** Listens while the phone is linked, reconnecting after failures; returns only when cancelled. Never throws. */
    public suspend fun listen()
}

/** The event stream, behind an interface so the reconnect logic is tested without a server. */
internal fun interface PatientEventSource {
    fun events(): Flow<PatientEventPayload>
}

@Singleton
internal class SseLiveUpdates
    @Inject
    constructor(
        private val source: PatientEventSource,
        private val sessionRepository: SessionRepository,
        private val configRepository: ConfigRepository,
        private val taskRepository: TaskRepository,
        private val tokenStore: AuthTokenStore,
        private val clock: Clock,
    ) : LiveUpdates {
        private var lastCatchUp: Instant? = null

        override suspend fun listen() {
            sessionRepository.state
                .map { it is SessionState.Linked }
                .distinctUntilChanged()
                .collectLatest { linked -> if (linked) connectLoop() }
        }

        /** Connects, reconnecting with exponential backoff until the server has no stream or the session ends. */
        private suspend fun connectLoop() {
            var backoff = INITIAL_BACKOFF
            while (true) {
                val openedAt = clock.instant()
                val stop =
                    try {
                        source.events().collect { handle(it) }
                        false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AppError) {
                        e.isFinal()
                    }
                if (stop) return
                // A connection that stayed up a while was healthy: start the backoff again from the beginning.
                if (Duration.between(openedAt, clock.instant()) >= STABLE_CONNECTION) backoff = INITIAL_BACKOFF
                delay(backoff.toMillis())
                backoff = minOf(backoff.multipliedBy(2), MAX_BACKOFF)
            }
        }

        private suspend fun handle(event: PatientEventPayload) {
            when (event.type) {
                PatientEventType.CONNECTED -> catchUp()
                PatientEventType.CONFIG_UPDATED, PatientEventType.SESSIONS_UPDATED -> configRepository.refresh()
                PatientEventType.TASKS_UPDATED -> taskRepository.refresh()
                PatientEventType.PATIENT_DELETED -> tokenStore.clear(SessionEndReason.PATIENT_DELETED)
                PatientEventType.unknown_default_open_api -> Unit
            }
        }

        /** Changes made while the app was away are not replayed: refetch everything, at most once a minute. */
        private suspend fun catchUp() {
            val now = clock.instant()
            val last = lastCatchUp
            if (last != null && Duration.between(last, now) < CATCH_UP_INTERVAL) return
            lastCatchUp = now
            configRepository.refresh()
            taskRepository.refresh()
        }

        /** `404`: this server has no event stream (older backend, mock); `401`: the session has ended. */
        private fun AppError.isFinal(): Boolean =
            this is AppError.Unauthorized || (this is AppError.Server && status == HTTP_NOT_FOUND)

        internal companion object {
            val INITIAL_BACKOFF: Duration = Duration.ofSeconds(1)
            val MAX_BACKOFF: Duration = Duration.ofMinutes(1)
            val STABLE_CONNECTION: Duration = Duration.ofSeconds(30)
            val CATCH_UP_INTERVAL: Duration = Duration.ofMinutes(1)
            private const val HTTP_NOT_FOUND = 404
        }
    }
