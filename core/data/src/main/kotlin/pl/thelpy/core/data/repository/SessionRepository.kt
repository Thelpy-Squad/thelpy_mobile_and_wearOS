package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.database.DatabaseCleaner
import pl.thelpy.core.datastore.AuthTokens
import pl.thelpy.core.datastore.LocalStoreCleaner
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.datastore.StoredSession
import pl.thelpy.core.network.auth.AuthEvents
import pl.thelpy.core.network.error.bodyOrThrow
import pl.thelpy.core.network.error.requireSuccess
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.api.PatientApi
import pl.thelpy.core.network.generated.model.LinkRequest
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** Whether this phone is linked to a patient (root navigation decision, T-030). */
public sealed interface SessionState {
    /** Never linked, signed out, or all data deleted: onboarding (P01). */
    public data object SignedOut : SessionState

    public data class Linked(
        val patientId: String,
        val alias: String,
    ) : SessionState

    /**
     * The server rejected the refresh token: tokens are cleared, local private data and the outbox are kept;
     * the app shows the link screen (P03) with an explanation (T-045). Not persisted: after a restart this is
     * [SignedOut].
     */
    public data object Expired : SessionState
}

public data class LinkedPatient(
    val patientId: String,
    val alias: String,
)

/** Something else to erase when the patient deletes all data (scheduled work, notifications, …). */
public fun interface LocalDataEraser {
    public suspend fun erase()
}

public interface SessionRepository {
    public val state: Flow<SessionState>

    /**
     * Links this phone with the code from the therapist (`POST /patient/link`). The code is normalized (`k7m-4qx`
     * → `K7M4QX`). Failures: [AppError.InvalidCode], [AppError.ExpiredCode], [AppError.Network],
     * [AppError.Server] (e.g. `429 RATE_LIMITED`).
     */
    public suspend fun link(code: String): Result<LinkedPatient>

    /** Forgets the tokens and the patient; private data on the phone stays. */
    public suspend fun signOut()

    /**
     * "Usuń wszystkie moje dane": asks the server to delete the patient (`DELETE /patient`), then erases every local
     * table, DataStore, scheduled work and notification. If the server cannot be reached, nothing is erased and the
     * failure is returned, so the patient can retry or choose [deleteLocalData]. An expired session
     * ([AppError.Unauthorized]) cannot reach the server any more, so local data is erased anyway.
     */
    public suspend fun deleteAllData(): Result<Unit>

    /** Erases everything stored on this phone without contacting the server. */
    public suspend fun deleteLocalData()
}

@Singleton
internal class DefaultSessionRepository
    @Inject
    constructor(
        private val authApi: AuthApi,
        private val patientApi: PatientApi,
        private val sessionStore: SessionStore,
        private val authEvents: AuthEvents,
        private val localDataWiper: LocalDataWiper,
        private val clock: Clock,
    ) : SessionRepository {
        private val expired = MutableStateFlow(false)

        override val state: Flow<SessionState> =
            channelFlow {
                // The authenticator has already cleared the tokens when this fires.
                launch { authEvents.sessionExpired.collect { expired.value = true } }
                combine(sessionStore.session, expired) { session, isExpired ->
                    when {
                        session != null -> SessionState.Linked(session.patientId, session.alias)
                        isExpired -> SessionState.Expired
                        else -> SessionState.SignedOut
                    }
                }.distinctUntilChanged().collect { send(it) }
            }

        // Retrofit suspend calls and DataStore are main-safe: no dispatcher switch needed.
        override suspend fun link(code: String): Result<LinkedPatient> =
            appResultOf {
                val response = authApi.linkPatient(LinkRequest(code = normalizeLinkCode(code))).bodyOrThrow()
                val session =
                    StoredSession(
                        patientId = response.patientId.toString(),
                        alias = response.alias,
                        tokens =
                            AuthTokens(
                                accessToken = response.accessToken,
                                refreshToken = response.refreshToken,
                                accessTokenExpiresAt = clock.instant().plusSeconds(response.expiresIn.toLong()),
                            ),
                    )
                sessionStore.save(session)
                expired.value = false
                LinkedPatient(session.patientId, session.alias)
            }

        override suspend fun signOut() {
            sessionStore.clear()
            expired.value = false
        }

        override suspend fun deleteAllData(): Result<Unit> {
            val error = appResultOf { patientApi.deletePatient().requireSuccess() }.exceptionOrNull()
            return if (error == null || error is AppError.Unauthorized) {
                deleteLocalData()
                Result.success(Unit)
            } else {
                Result.failure(error)
            }
        }

        override suspend fun deleteLocalData() {
            localDataWiper.wipe()
            expired.value = false
        }
    }

/** Erases everything stored on the phone: scheduled work and notifications first, then Room and DataStore. */
internal class LocalDataWiper
    @Inject
    constructor(
        private val databaseCleaner: DatabaseCleaner,
        private val localStoreCleaner: LocalStoreCleaner,
        private val erasers: Set<@JvmSuppressWildcards LocalDataEraser>,
    ) {
        suspend fun wipe() {
            erasers.forEach { it.erase() }
            databaseCleaner.clearAll()
            localStoreCleaner.clearAll()
        }
    }

/** `k7m-4qx ` → `K7M4QX`: the code is shown with a dash and may be typed in any case. */
internal fun normalizeLinkCode(code: String): String = code.filter { it.isLetterOrDigit() }.uppercase()
