package pl.thelpy.core.datastore

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.testing.fakes.FakeCryptoProvider
import java.io.File
import java.time.Instant

class LocalStoreCleanerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val crypto = FakeCryptoProvider()

    @Test
    fun clearAllWipesSessionAndSettings() =
        runTest {
            val sessionStore =
                DataStoreSessionStore(createSessionDataStore(crypto, backgroundScope) { File(tmp.root, "s.enc") })
            val settingsStore =
                DataStoreSettingsStore(createSettingsDataStore(crypto, backgroundScope) { File(tmp.root, "p.enc") })
            sessionStore.save(
                StoredSession("patient-27", "P-27", AuthTokens("a", "r", Instant.parse("2026-03-02T09:00:00Z"))),
            )
            settingsStore.update { it.copy(onboardingCompleted = true, appLockEnabled = false) }

            DataStoreLocalStoreCleaner(sessionStore, settingsStore).clearAll()

            assertNull(sessionStore.session.first())
            assertEquals(AppSettings(), settingsStore.settings.first())
        }
}
