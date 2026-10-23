package pl.thelpy.wear

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.link.SendIntervalSource
import pl.thelpy.wear.ui.DebugTools
import java.time.Duration
import java.util.Optional
import javax.inject.Inject

/**
 * W-012: the release graph (Hilt, release source set) has no debug tools and no send-interval override; the brief's
 * 5-minute bundle is fixed.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
internal class ReleaseBindingsTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var debugTools: Optional<DebugTools>

    @Inject lateinit var interval: SendIntervalSource

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun releaseHasNoDebugToolsAndAFixedFiveMinuteInterval() =
        runBlocking {
            assertFalse(debugTools.isPresent)
            assertEquals(Duration.ofMinutes(WearConfig.SEND_INTERVAL_MINUTES), interval.sendInterval())
        }
}
