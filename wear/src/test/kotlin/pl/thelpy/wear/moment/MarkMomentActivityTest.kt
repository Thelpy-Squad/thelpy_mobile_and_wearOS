package pl.thelpy.wear.moment

import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.core.model.WatchPaths
import pl.thelpy.wear.di.HapticsModule
import pl.thelpy.wear.di.LinkModule
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.MessageSender
import pl.thelpy.wear.outbox.BatchOutbox
import java.time.Duration
import javax.inject.Inject

/**
 * W-008: [MarkMomentActivity] as the tile opens it, with the app's real Hilt graph (outbox, PhoneLink) and only the
 * Data Layer and the vibrator faked. One mark per start, "Zapisano moment" after the haptic, then it finishes, with
 * or without a phone nearby.
 */
@HiltAndroidTest
@UninstallModules(LinkModule::class, HapticsModule::class)
@RunWith(AndroidJUnit4::class)
@Config(
    application = HiltTestApplication::class,
    qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav",
)
internal class MarkMomentActivityTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val fakeSender = FakeMessageSender(nearbyNode = null)
    private val fakeHaptics = FakeHaptics()

    @BindValue
    @JvmField
    val sender: MessageSender = fakeSender

    @BindValue
    @JvmField
    val haptics: Haptics = fakeHaptics

    @Inject
    lateinit var outbox: BatchOutbox

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun withAPhoneNearbyTheMarkIsSentConfirmedAndTheActivityFinishes() {
        fakeSender.nearbyNode = FakeMessageSender.PHONE

        ActivityScenario.launch(MarkMomentActivity::class.java).use { scenario ->
            compose.waitUntil(timeoutMillis = WAIT_MILLIS) {
                shadowOf(Looper.getMainLooper()).idle()
                fakeHaptics.confirmations == 1
            }
            compose.onNodeWithContentDescription(SAVED).assertExists()
            assertEquals(listOf(WatchPaths.MOMENT_MARK), fakeSender.sent.map { it.path })
            assertEquals(0, runBlocking { outbox.pendingMarks() }.size)

            assertFinishesAfterTheConfirmation(scenario)
        }
        assertEquals(1, fakeHaptics.confirmations)
    }

    @Test
    fun withoutAPhoneTheMarkIsQueuedAndStillConfirmed() {
        ActivityScenario.launch(MarkMomentActivity::class.java).use { scenario ->
            compose.waitUntil(timeoutMillis = WAIT_MILLIS) {
                shadowOf(Looper.getMainLooper()).idle()
                fakeHaptics.confirmations == 1
            }
            compose.onNodeWithContentDescription(SAVED).assertExists()
            assertEquals(emptyList<String>(), fakeSender.sent.map { it.path })
            assertEquals(1, runBlocking { outbox.pendingMarks() }.size)

            assertFinishesAfterTheConfirmation(scenario)
        }
    }

    /**
     * Robolectric leaves a finished activity RESUMED, so this checks that it asked to finish once the confirmation
     * time has passed (the exact timing is MarkMomentViewModelTest's).
     */
    private fun assertFinishesAfterTheConfirmation(scenario: ActivityScenario<MarkMomentActivity>) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(MarkMomentViewModel.CONFIRMATION_MILLIS))
        assertTrue(scenario.isFinishing())
    }

    private fun ActivityScenario<MarkMomentActivity>.isFinishing(): Boolean {
        var finishing = false
        onActivity { finishing = it.isFinishing }
        return finishing
    }

    private companion object {
        const val SAVED = "Zapisano moment"
        const val WAIT_MILLIS = 10_000L
    }
}
