package pl.thelpy.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import pl.thelpy.core.datastore.crypto.CryptoProvider
import java.io.File
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SessionDataStore

@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class SettingsDataStore

/** Encrypted session file; an unreadable file (e.g. the Keystore key is gone) is replaced by "not linked". */
internal fun createSessionDataStore(
    crypto: CryptoProvider,
    scope: CoroutineScope,
    produceFile: () -> File,
): DataStore<SessionDocument> =
    createEncryptedDataStore(
        serializer = EncryptedJsonSerializer(crypto, SessionDocument.serializer(), SessionDocument()),
        scope = scope,
        produceFile = produceFile,
    )

/** Encrypted settings file; an unreadable file is replaced by defaults. */
internal fun createSettingsDataStore(
    crypto: CryptoProvider,
    scope: CoroutineScope,
    produceFile: () -> File,
): DataStore<SettingsDocument> =
    createEncryptedDataStore(
        serializer = EncryptedJsonSerializer(crypto, SettingsDocument.serializer(), SettingsDocument()),
        scope = scope,
        produceFile = produceFile,
    )

/**
 * Okio storage (scratch file + atomic move) instead of the `File`-based one: its replace is atomic on every JVM,
 * while `File.renameTo` cannot overwrite on Windows, which broke the second write in local JVM tests.
 */
private fun <T> createEncryptedDataStore(
    serializer: EncryptedJsonSerializer<T>,
    scope: CoroutineScope,
    produceFile: () -> File,
): DataStore<T> =
    DataStoreFactory.create(
        storage =
            OkioStorage(FileSystem.SYSTEM, serializer) {
                produceFile().absoluteFile.toOkioPath()
            },
        corruptionHandler = ReplaceFileCorruptionHandler { serializer.defaultValue },
        scope = scope,
    )
