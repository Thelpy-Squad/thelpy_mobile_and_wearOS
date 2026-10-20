package pl.thelpy.core.datastore

import app.cash.turbine.test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.core.testing.fakes.FakeCryptoProvider
import java.io.File
import java.time.Instant

class SessionStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val crypto = FakeCryptoProvider()
    private val file: File by lazy { File(tmp.root, "session.json.enc") }

    private val session =
        StoredSession(
            patientId = "3f1c2a9e-27aa-4b6e-9c11-000000000027",
            alias = "P-27",
            tokens = AuthTokens("access-P27-1", "refresh-P27-1", Instant.parse("2026-03-02T09:15:00Z")),
        )

    private fun TestScope.openStore(scope: CoroutineScope = backgroundScope): SessionStore =
        DataStoreSessionStore(createSessionDataStore(crypto, scope) { file })

    @Test
    fun emptyStoreHasNoSession() =
        runTest {
            assertNull(openStore().session.first())
        }

    @Test
    fun saveRoundTripsThroughTheEncryptedFile() =
        runTest {
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            openStore(scope).save(session)
            scope.cancel()
            advanceUntilIdle()

            val bytes = file.readBytes()
            val raw = String(bytes, Charsets.ISO_8859_1)
            assertFalse(raw.contains("access-P27-1"))
            assertFalse(raw.contains("refresh-P27-1"))
            assertFalse(raw.contains("P-27"))
            assertTrue(crypto.encryptCalls.count > 0)

            assertEquals(session, openStore().session.first())
        }

    @Test
    fun updateTokensKeepsIdentity() =
        runTest {
            val store = openStore()
            store.save(session)
            val refreshed = AuthTokens("access-P27-2", "refresh-P27-2", Instant.parse("2026-03-02T10:15:00Z"))

            store.updateTokens(refreshed)

            assertEquals(session.copy(tokens = refreshed), store.session.first())
        }

    @Test
    fun updateTokensWithoutSessionIsNoOp() =
        runTest {
            val store = openStore()
            store.updateTokens(session.tokens)
            assertNull(store.session.first())
        }

    @Test
    fun clearRemovesTheSession() =
        runTest {
            val store = openStore()
            store.session.test {
                assertNull(awaitItem())
                store.save(session)
                assertEquals(session, awaitItem())
                store.clear()
                assertNull(awaitItem())
            }
            assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("P-27"))
        }

    @Test
    fun undecryptableFileFallsBackToNoSession() =
        runTest {
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
            openStore(scope).save(session)
            scope.cancel()
            advanceUntilIdle()
            crypto.failDecrypt = true

            val store = openStore()
            assertNull(store.session.first())

            crypto.failDecrypt = false
            store.save(session)
            assertEquals(session, store.session.first())
        }

    @Test
    fun garbageFileFallsBackToNoSession() =
        runTest {
            file.writeBytes("not encrypted".encodeToByteArray())
            assertNull(openStore().session.first())
        }

    @Test
    fun tokensAreNotPrinted() {
        assertFalse(session.toString().contains("access-P27-1"))
        assertFalse(session.toString().contains("refresh-P27-1"))
    }
}
