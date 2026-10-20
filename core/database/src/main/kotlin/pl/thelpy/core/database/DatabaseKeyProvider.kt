package pl.thelpy.core.database

/**
 * Source of the 32-byte SQLCipher key (SPEC §12). Implemented in `:core:data` on top of the Keystore-wrapped key in
 * DataStore (`:core:datastore`), so this module stays free of DataStore and Keystore.
 *
 * Both calls block (file read + Keystore operation); [KeyedOpenHelperFactory] only calls them on the thread that
 * opens the database (a Room query thread), never while the database object is built.
 */
public interface DatabaseKeyProvider {
    /** The stored key, or `null` when there is none or it cannot be unwrapped (e.g. the Keystore entry is gone). */
    public fun existingKey(): ByteArray?

    /** Creates a new random key, stores it (replacing any old one) and returns it. */
    public fun createKey(): ByteArray

    public companion object {
        /** AES-256 key length used by SQLCipher. */
        public const val KEY_SIZE_BYTES: Int = 32
    }
}
