package pl.thelpy.wear

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.arousal.ArousalRunner
import pl.thelpy.wear.arousal.VerdictAckRoute
import pl.thelpy.wear.link.AckRoute
import pl.thelpy.wear.sensing.RawReadingListener
import pl.thelpy.wear.service.WatchDataEraser
import javax.inject.Inject

/**
 * D-104, compiled release variant: the on-watch model runs in release too. The runner hears the readings and is
 * erased with the watch data, the verdict acks have their route and the model file ships as an asset; the field
 * test's raw recording stays off and the model's Logcat log is not in the release variant.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
internal class ReleaseArousalTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var listeners: Set<@JvmSuppressWildcards RawReadingListener>

    @Inject lateinit var erasers: Set<@JvmSuppressWildcards WatchDataEraser>

    @Inject lateinit var routes: Set<@JvmSuppressWildcards AckRoute>

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun theFieldTestIsOff() {
        assertFalse(BuildConfig.AROUSAL_TEST)
    }

    @Test
    fun theModelIsBound() {
        assertEquals(listOf(ArousalRunner::class.java), listeners.map { it.javaClass })
        assertTrue(erasers.any { it is ArousalRunner })
        assertTrue(routes.any { it is VerdictAckRoute })
    }

    @Test
    fun theModelFileIsAnAsset() {
        ApplicationProvider.getApplicationContext<Context>().assets.open(MODEL_ASSET).use { stream ->
            assertTrue(stream.read() >= 0)
        }
    }

    @Test
    fun theModelLogsNothingInRelease() {
        assertThrows(ClassNotFoundException::class.java) { Class.forName(DEBUG_LOG_CLASS) }
    }

    private companion object {
        const val MODEL_ASSET = "arousal/app_field.json"
        const val DEBUG_LOG_CLASS = "pl.thelpy.wear.arousal.AndroidArousalLog"
    }
}
