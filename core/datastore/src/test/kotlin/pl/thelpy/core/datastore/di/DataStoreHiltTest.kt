package pl.thelpy.core.datastore.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.datastore.AuthTokens
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.datastore.StoredSession
import pl.thelpy.core.datastore.crypto.CryptoProvider
import pl.thelpy.core.testing.fakes.FakeCryptoProvider
import java.time.Instant
import javax.inject.Inject

/** `TestCryptoModule` (`:core:testing`) replaces the Keystore binding, so the real stores work under Robolectric. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class DataStoreHiltTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var crypto: CryptoProvider

    @Inject
    lateinit var fakeCrypto: FakeCryptoProvider

    @Inject
    lateinit var sessionStore: SessionStore

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun keystoreProviderIsReplacedByTheFake() {
        assertTrue(crypto is FakeCryptoProvider)
        assertSame(fakeCrypto, crypto)
    }

    @Test
    fun injectedSessionStoreRoundTrips() =
        runTest {
            val session =
                StoredSession("patient-27", "P-27", AuthTokens("a", "r", Instant.parse("2026-03-02T09:00:00Z")))

            sessionStore.save(session)

            assertEquals(session, sessionStore.session.first())
            assertTrue(fakeCrypto.encryptCalls.count > 0)
        }

    /** `:app` binds the dispatchers in production. */
    @Module
    @InstallIn(SingletonComponent::class)
    object TestDispatchersModule {
        @Provides
        @IoDispatcher
        fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
    }
}
