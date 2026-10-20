package pl.thelpy.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper

/**
 * Opens the database with a key from [keyProvider], resolved lazily on first access (T-070).
 *
 * Room creates the open helper while the database object is built, which may happen on the main thread (Hilt
 * injection). Reading and unwrapping the key is I/O plus a Keystore operation, so the real helper is only created
 * when Room first asks for a connection, on its query thread.
 *
 * First run (no usable key): any existing database file is deleted before a new key is created, because it cannot
 * be opened anyway — it is either a plaintext database from a build before T-070 or was encrypted with a key that is
 * gone. Deleting first makes a crash between the two steps harmless (the next start deletes again and creates).
 *
 * [delegate] builds the real factory for a key (SQLCipher in production; any factory in tests).
 */
internal class KeyedOpenHelperFactory(
    private val keyProvider: DatabaseKeyProvider,
    private val delegate: (key: ByteArray) -> SupportSQLiteOpenHelper.Factory,
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        DeferredOpenHelper(configuration.name) {
            val key =
                keyProvider.existingKey() ?: run {
                    configuration.name?.let { configuration.context.deleteDatabase(it) }
                    keyProvider.createKey()
                }
            delegate(key).create(configuration)
        }
}

/** Creates the real helper on first use and replays the write-ahead-logging setting Room sets before that. */
private class DeferredOpenHelper(
    override val databaseName: String?,
    private val createHelper: () -> SupportSQLiteOpenHelper,
) : SupportSQLiteOpenHelper {
    private val lock = Any()
    private var helper: SupportSQLiteOpenHelper? = null
    private var writeAheadLogging: Boolean? = null

    override val writableDatabase: SupportSQLiteDatabase
        get() = helper().writableDatabase

    override val readableDatabase: SupportSQLiteDatabase
        get() = helper().readableDatabase

    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        synchronized(lock) {
            writeAheadLogging = enabled
            helper?.setWriteAheadLoggingEnabled(enabled)
        }
    }

    override fun close() {
        synchronized(lock) { helper?.close() }
    }

    private fun helper(): SupportSQLiteOpenHelper =
        synchronized(lock) {
            helper ?: createHelper().also { created ->
                writeAheadLogging?.let(created::setWriteAheadLoggingEnabled)
                helper = created
            }
        }
}

/**
 * The key in SQLCipher's raw-key format (`x'<64 hex digits>'`): SQLCipher uses it as the AES key directly instead of
 * deriving one with PBKDF2, which would only slow down every open (the key is already 256 random bits).
 */
internal fun sqlCipherRawKey(key: ByteArray): ByteArray {
    require(key.size == DatabaseKeyProvider.KEY_SIZE_BYTES) { "Database key must be 32 bytes, was ${key.size}" }
    val hex =
        buildString(key.size * 2) {
            key.forEach { byte ->
                val value = byte.toInt() and BYTE_MASK
                append(HEX_DIGITS[value ushr NIBBLE_BITS])
                append(HEX_DIGITS[value and NIBBLE_MASK])
            }
        }
    return "x'$hex'".encodeToByteArray()
}

private const val HEX_DIGITS = "0123456789abcdef"
private const val BYTE_MASK = 0xFF
private const val NIBBLE_MASK = 0x0F
private const val NIBBLE_BITS = 4
