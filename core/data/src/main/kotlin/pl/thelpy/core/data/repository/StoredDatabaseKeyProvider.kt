package pl.thelpy.core.data.repository

import kotlinx.coroutines.runBlocking
import pl.thelpy.core.database.DatabaseKeyProvider
import pl.thelpy.core.datastore.DatabaseKeyStore
import javax.inject.Inject

/**
 * The database's key source (T-070), backed by the Keystore-wrapped key in DataStore ([DatabaseKeyStore]).
 *
 * Blocking by contract: SQLCipher needs the key synchronously when Room opens its first connection, which happens on
 * a Room query thread (never the main thread: the open is deferred by `KeyedOpenHelperFactory`).
 */
internal class StoredDatabaseKeyProvider
    @Inject
    constructor(
        private val keyStore: DatabaseKeyStore,
    ) : DatabaseKeyProvider {
        override fun existingKey(): ByteArray? = runBlocking { keyStore.read() }

        override fun createKey(): ByteArray = runBlocking { keyStore.create() }
    }
