package pl.thelpy.app.remote

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import okhttp3.Interceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.BuildConfig
import pl.thelpy.app.debug.DebugControls
import pl.thelpy.core.network.di.AppInterceptors
import pl.thelpy.core.network.di.BaseUrl
import javax.inject.Inject

/** The remote flavor uses the real client: only remoteDebug adds the API logger (D-098), no debug controls. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class RemoteWiringTest {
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
    fun onlyRemoteDebugAddsTheApiLogger() {
        val expected = if (BuildConfig.DEBUG) listOf("ApiLoggingInterceptor") else emptyList()
        assertEquals(expected, interceptors.map { it::class.simpleName })
    }

    @Test
    fun debugControlsAreNoOp() {
        assertTrue(debugControls is NoOpDebugControls)
        assertFalse(debugControls.available)
        assertTrue(debugControls.scenarios.isEmpty())
        debugControls.setScenario("server-error")
        assertEquals("", debugControls.settings.value.scenario)
    }

    @Test
    fun baseUrlComesFromBuildConfig() {
        assertEquals(BuildConfig.BASE_URL, baseUrl)
    }
}
