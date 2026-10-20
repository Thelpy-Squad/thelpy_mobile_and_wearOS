package pl.thelpy.core.datastore

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/** The linked patient and the auth tokens (`POST /patient/link`, `POST /auth/refresh`). Encrypted on disk. */
public data class StoredSession(
    val patientId: String,
    /** Pseudonym given by the therapist (e.g. "P-27"). */
    val alias: String,
    val tokens: AuthTokens,
)

/** Access/refresh token pair. [accessTokenExpiresAt] = time of receipt (injected clock) + `expiresIn`. */
public data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val accessTokenExpiresAt: Instant,
) {
    /** Never prints the tokens (they must not end up in logs). */
    override fun toString(): String =
        "AuthTokens(accessToken=***, refreshToken=***, accessTokenExpiresAt=$accessTokenExpiresAt)"
}

/** Persistent session: `null` means not linked (onboarding), or signed out / expired. */
public interface SessionStore {
    public val session: Flow<StoredSession?>

    public suspend fun save(session: StoredSession)

    /** Replaces the tokens after a refresh; no-op when there is no session (signed out in the meantime). */
    public suspend fun updateTokens(tokens: AuthTokens)

    public suspend fun clear()
}
