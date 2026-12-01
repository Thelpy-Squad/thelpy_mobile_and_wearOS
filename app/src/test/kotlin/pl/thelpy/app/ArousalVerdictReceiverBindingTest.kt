package pl.thelpy.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import java.util.Optional
import javax.inject.Inject

/**
 * D-104: the on-watch model makes moments in every build, so the watch's verdict receiver is bound in every variant,
 * debug, release and `remoteReleaseCheck` alike. Runs in every variant, so it checks the build it runs in.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
class ArousalVerdictReceiverBindingTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var receiver: Optional<ArousalVerdictReceiver>

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun receiverIsPresentInEveryBuild() {
        assertTrue(receiver.isPresent)
    }
}
