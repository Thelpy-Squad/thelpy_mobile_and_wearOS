package pl.thelpy.wear

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
import pl.thelpy.wear.moment.FakeHaptics
import pl.thelpy.wear.moment.Haptics
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.outbox.batchEndingAt
import java.time.Clock
import javax.inject.Inject

/**
 * W-011 with the app's real Hilt graph (Data Layer and vibrator faked): the launcher shows the status screen, opening
 * it flushes the outbox, and the toggle without the sim permission opens the permissions screen. Sim flavor only: the
 * permission flow it drives (ACTIVITY_RECOGNITION gates the sim service, D-065) differs on samsung.
 */
@HiltAndroidTest
@UninstallModules(LinkModule::class, HapticsModule::class)
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
internal class MainActivityTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val fakeSender = FakeMessageSender()

    @BindValue
    @JvmField
    val sender: MessageSender = fakeSender

    @BindValue
    @JvmField
    val haptics: Haptics = FakeHaptics()

    @Inject lateinit var outbox: BatchOutbox

    @Inject lateinit var clock: Clock

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun openingTheAppShowsTheStatusAndFlushes() {
        runBlocking { outbox.enqueue(batchEndingAt(clock.instant(), id = 1)) }

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(timeoutMillis = WAIT_MILLIS) {
                shadowOf(Looper.getMainLooper()).idle()
                fakeSender.sent.isNotEmpty()
            }
            compose.onNodeWithText("Zbieraj dane").assertIsDisplayed()
            assertEquals(listOf(WatchPaths.SENSOR_BATCH), fakeSender.sent.map { it.path })
        }
    }

    @Test
    fun theToggleWithoutPermissionOpensThePermissionsScreen() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .denyPermissions("android.permission.ACTIVITY_RECOGNITION")

        ActivityScenario.launch(MainActivity::class.java).use {
            // Under a loaded gate the status screen may not be composed yet.
            compose.waitUntil(timeoutMillis = WAIT_MILLIS) {
                shadowOf(Looper.getMainLooper()).idle()
                runCatching { compose.onNodeWithText("Zbieraj dane").assertExists() }.isSuccess
            }
            compose.onNodeWithText("Zbieraj dane").performClick()
            compose.waitUntil(timeoutMillis = WAIT_MILLIS) {
                shadowOf(Looper.getMainLooper()).idle()
                runCatching { compose.onNodeWithText("Uprawnienia").assertExists() }.isSuccess
            }
            compose.onNodeWithText("Aktywność fizyczna").assertExists()
        }
    }

    private companion object {
        const val WAIT_MILLIS = 10_000L
    }
}
