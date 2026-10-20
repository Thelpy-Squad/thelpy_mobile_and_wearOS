package pl.thelpy.app.mock

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import okhttp3.Interceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.core.network.di.AppInterceptors
import pl.thelpy.core.network.di.BaseUrl
import javax.inject.Inject

/** The mock flavor plugs [MockInterceptor] into the real network stack and exposes [MockSettings]. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class MockWiringTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    @AppInterceptors
    lateinit var interceptors: Set<@JvmSuppressWildcards Interceptor>

    @Inject
    lateinit var debugControls: DebugControls

    @Inject
    @BaseUrl
    lateinit var baseUrl: String

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun mockInterceptorIsTheOnlyAppInterceptor() {
        assertEquals(listOf(MockInterceptor::class), interceptors.map { it::class })
    }

    @Test
    fun debugControlsAreTheMockSettings() {
        assertTrue(debugControls is MockSettings)
        assertTrue(debugControls.available)
        assertEquals(MockScenario.entries.map { it.id }, debugControls.scenarios)
        assertEquals(listOf(0L, 300L, 1_500L), debugControls.latencyOptionsMs)
    }

    @Test
    fun baseUrlIsTheMockOrigin() {
        assertEquals("https://mock.thelpy.local/", baseUrl)
    }
}
