package pl.thelpy.core.datastore

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.core.testing.fakes.FakeCryptoProvider
import java.io.File

/** T-070: the SQLCipher key is random, stored only wrapped by the crypto provider, and unwraps to the same bytes. */
class DatabaseKeyStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val crypto = FakeCryptoProvider()
    private val file: File by lazy { File(tmp.root, "database_key.enc") }

    private fun TestScope.openStore(scope: CoroutineScope = backgroundScope): DatabaseKeyStore =
        DataStoreDatabaseKeyStore(createDatabaseKeyDataStore(scope) { file }, crypto)

    /** Writes with a store whose scope is closed afterwards, so a second store may open the same file. */
    private suspend fun TestScope.createInClosedStore(): ByteArray {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        val key = openStore(scope).create()
        scope.cancel()
        advanceUntilIdle()
        return key
    }

    @Test
    fun noKeyBeforeFirstRun() =
        runTest {
            assertNull(openStore().read())
        }

    @Test
    fun createdKeyIsWrappedOnDiskAndUnwrapsToTheSameBytes() =
        runTest {
            val key = createInClosedStore()

            assertEquals(DatabaseKeyStore.KEY_SIZE_BYTES, key.size)
            assertEquals(1, crypto.encryptCalls.count)
            val onDisk = file.readBytes()
            assertFalse("key must not be stored in plaintext", onDisk.containsSequence(key))
            assertArrayEquals(key, crypto.decrypt(onDisk))

            assertArrayEquals(key, openStore().read())
        }

    @Test
    fun everyCreatedKeyIsNewAndReplacesTheOldOne() =
        runTest {
            val store = openStore()
            val first = store.create()
            val second = store.create()

            assertFalse(first.contentEquals(second))
            assertArrayEquals(second, store.read())
        }

    @Test
    fun keyThatCannotBeUnwrappedReadsAsMissing() =
        runTest {
            createInClosedStore()
            crypto.failDecrypt = true

            assertNull(openStore().read())
        }

    @Test
    fun foreignOrTruncatedBlobReadsAsMissing() =
        runTest {
            file.writeBytes("not-a-wrapped-key".encodeToByteArray())
            assertNull(openStore().read())
        }

    @Test
    fun wrappedKeyOfWrongLengthReadsAsMissing() =
        runTest {
            file.writeBytes(crypto.encrypt(ByteArray(DatabaseKeyStore.KEY_SIZE_BYTES / 2)))
            assertNull(openStore().read())
        }

    @Test
    fun newKeyAfterLostKeystoreKeyIsReadable() =
        runTest {
            createInClosedStore()
            crypto.failDecrypt = true
            val store = openStore()
            assertNull(store.read())
            crypto.failDecrypt = false

            val replacement = store.create()

            assertNotNull(store.read())
            assertArrayEquals(replacement, store.read())
        }

    private fun ByteArray.containsSequence(part: ByteArray): Boolean =
        (0..size - part.size).any { start -> part.indices.all { this[start + it] == part[it] } }
}
