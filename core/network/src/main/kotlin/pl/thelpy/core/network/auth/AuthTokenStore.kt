package pl.thelpy.core.network.auth

/** The token pair of a linked device. Never logged, never sent anywhere except the `Authorization` header. */
public data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    /** Access token lifetime reported with a refreshed pair (`TokenResponse.expiresIn`), `null` when not known. */
    val expiresInSeconds: Int? = null,
) {
    override fun toString(): String = "AuthTokens(***)"
}

/**
 * Storage of the current token pair, used by [AuthInterceptor] and [TokenAuthenticator]. Declared here because
 * `:core:network` must not depend on `:core:datastore`; implemented in `:core:data` over the encrypted
 * `SessionStore` and bound in `:app` (CLAUDE.md "Upward calls go through interfaces").
 */
public interface AuthTokenStore {
    /** Current tokens, `null` when the device is not linked. */
    public suspend fun current(): AuthTokens?

    /** Replaces the stored pair after a successful refresh (the refresh token rotates). */
    public suspend fun update(tokens: AuthTokens)

    /** Forgets the tokens: the server ended the session for [reason]. */
    public suspend fun clear(reason: SessionEndReason = SessionEndReason.EXPIRED)
}

/** Why the server ended the session. */
public enum class SessionEndReason {
    /** The refresh token was rejected (`INVALID_REFRESH`, T-045). */
    EXPIRED,

    /** The therapist deleted the patient account (`401 PATIENT_DELETED` or the `PATIENT_DELETED` event, D-099). */
    PATIENT_DELETED,
}
