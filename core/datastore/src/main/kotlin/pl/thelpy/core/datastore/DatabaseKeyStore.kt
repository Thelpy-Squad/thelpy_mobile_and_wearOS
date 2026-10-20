package pl.thelpy.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioSerializer
import androidx.datastore.core.okio.OkioStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import pl.thelpy.core.datastore.crypto.CryptoProvider
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

/**
 * The SQLCipher database key (T-070, SPEC §12): 32 random bytes, stored only wrapped (encrypted) by [CryptoProvider]
 * (AES-GCM key in Android Keystore). Not cleared by "Usuń wszystkie moje dane": the database stays open and is
 * emptied table by table, so it keeps its key.
 */
public interface DatabaseKeyStore {
    /** The unwrapped key, or `null` when none is stored or it cannot be unwrapped (Keystore key gone, tampering). */
    public suspend fun read(): ByteArray?

    /** Generates a new random key, stores it wrapped (replacing any old one) and returns it. */
    public suspend fun create(): ByteArray

    public companion object {
        public const val KEY_SIZE_BYTES: Int = 32
    }
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class DatabaseKeyDataStore

@Singleton
internal class DataStoreDatabaseKeyStore
    @Inject
    constructor(
        @DatabaseKeyDataStore private val dataStore: DataStore<ByteArray>,
        private val crypto: CryptoProvider,
    ) : DatabaseKeyStore {
        private val random = SecureRandom()

        override suspend fun read(): ByteArray? {
            val wrapped = dataStore.data.first().takeIf { it.isNotEmpty() }
            val key =
                try {
                    wrapped?.let(crypto::decrypt)
                } catch (ignored: GeneralSecurityException) {
                    null
                }
            return key?.takeIf { it.size == DatabaseKeyStore.KEY_SIZE_BYTES }
        }

        override suspend fun create(): ByteArray {
            val key = ByteArray(DatabaseKeyStore.KEY_SIZE_BYTES).also(random::nextBytes)
            val wrapped = crypto.encrypt(key)
            dataStore.updateData { wrapped }
            return key
        }
    }

/** File holding only the wrapped key blob (already encrypted, so no JSON document around it). */
internal fun createDatabaseKeyDataStore(
    scope: CoroutineScope,
    produceFile: () -> File,
): DataStore<ByteArray> =
    DataStoreFactory.create(
        storage = OkioStorage(FileSystem.SYSTEM, RawBytesSerializer) { produceFile().absoluteFile.toOkioPath() },
        scope = scope,
    )

private object RawBytesSerializer : OkioSerializer<ByteArray> {
    override val defaultValue: ByteArray = ByteArray(0)

    override suspend fun readFrom(source: BufferedSource): ByteArray = source.readByteArray()

    override suspend fun writeTo(
        t: ByteArray,
        sink: BufferedSink,
    ) {
        sink.write(t)
    }
}
