package pl.thelpy.core.datastore.crypto

import java.security.GeneralSecurityException

/**
 * Authenticated encryption of small local blobs (DataStore documents; the database key in T-070), SPEC §12.
 *
 * Production: [KeystoreCryptoProvider] (AES-256-GCM, key in Android Keystore). Keystore does not exist on the JVM,
 * so tests use `FakeCryptoProvider` from `:core:testing` (installed for Hilt tests by `TestCryptoModule`).
 */
public interface CryptoProvider {
    /** Encrypts [plaintext]; the result is self-contained (IV and tag included) and differs on every call. */
    public fun encrypt(plaintext: ByteArray): ByteArray

    /**
     * Decrypts a blob produced by [encrypt] of the same provider.
     *
     * @throws GeneralSecurityException when the blob is malformed, tampered with, or the key is gone (e.g. app data
     *   restored on another device or the Keystore entry was wiped).
     */
    @Throws(GeneralSecurityException::class)
    public fun decrypt(ciphertext: ByteArray): ByteArray
}
