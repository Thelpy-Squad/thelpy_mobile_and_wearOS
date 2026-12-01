package pl.thelpy.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.sensors.ArousalVerdictReceiver
import java.util.Optional
import javax.inject.Inject

/**
 * Arousal field test (spec §5.8): the watch's verdict receiver is bound only by debug builds. Runs in every variant:
 * the debug variants inject a present receiver, release and `remoteReleaseCheck` an empty one. The flag that decides it
 * is `BuildConfig.AROUSAL_TEST`, so the test checks the build it runs in.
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
    fun receiverIsPresentExactlyWhenTheArousalTestIsOn() {
        assertEquals(BuildConfig.AROUSAL_TEST, receiver.isPresent)
    }
}
