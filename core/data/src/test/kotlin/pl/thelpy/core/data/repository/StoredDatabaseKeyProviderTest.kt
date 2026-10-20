package pl.thelpy.core.data.repository

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.datastore.DatabaseKeyStore

/** T-070: the database's blocking key source reads and creates through the wrapped-key store. */
class StoredDatabaseKeyProviderTest {
    private val store = InMemoryKeyStore()
    private val provider = StoredDatabaseKeyProvider(store)

    @Test
    fun noStoredKeyIsNull() {
        assertNull(provider.existingKey())
    }

    @Test
    fun createdKeyIsReturnedAndThenRead() {
        val created = provider.createKey()

        assertArrayEquals(store.key, created)
        assertArrayEquals(created, provider.existingKey())
    }

    private class InMemoryKeyStore : DatabaseKeyStore {
        var key: ByteArray? = null

        override suspend fun read(): ByteArray? = key

        override suspend fun create(): ByteArray = ByteArray(DatabaseKeyStore.KEY_SIZE_BYTES) { 1 }.also { key = it }
    }
}
