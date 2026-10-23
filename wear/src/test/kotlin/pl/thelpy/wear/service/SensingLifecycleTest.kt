package pl.thelpy.wear.service

import android.app.Application
import android.app.Notification
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.wear.di.ApplicationScope
import pl.thelpy.wear.di.LinkModule
import pl.thelpy.wear.di.SensorsModule
import pl.thelpy.wear.link.FakeMessageSender
import pl.thelpy.wear.link.MessageSender
import pl.thelpy.wear.sensing.FakeSensorTrackers
import pl.thelpy.wear.sensing.SensorTrackers
import javax.inject.Inject

/**
 * W-009 acceptance (Robolectric, Hilt): the "Zbieraj dane" toggle starts and stops the sensing service; the service
 * runs only with the required permissions, in the foreground with a notification without values, and stops itself
 * when the toggle goes off; boot restarts the collection only when the toggle is on. Real flavor permissions and
 * settings; fake trackers and Data Layer.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@UninstallModules(SensorsModule::class, LinkModule::class)
@RunWith(AndroidJUnit4::class)
internal class SensingLifecycleTest {
    @get:Rule
    val hilt = HiltAndroidRule(this)

    @BindValue
    @JvmField
    val trackers: SensorTrackers = FakeSensorTrackers()

    @BindValue
    @JvmField
    val sender: MessageSender = FakeMessageSender()

    @Inject lateinit var controller: CollectionController

    @Inject lateinit var settings: CollectionSettings

    @Inject lateinit var permissions: SensingPermissions

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val fakeTrackers: FakeSensorTrackers get() = trackers as FakeSensorTrackers

    @Before
    fun setUp() {
        hilt.inject()
    }

    private fun grantPermissions() {
        shadowOf(app).grantPermissions(*permissions.requested.toTypedArray())
    }

    private fun startedService(): String? = shadowOf(app).nextStartedService?.component?.className

    private fun stoppedService(): String? = shadowOf(app).nextStoppedService?.component?.className

    @Test
    fun toggleOnStartsTheServiceAndOffStopsIt() =
        runBlocking {
            grantPermissions()

            assertEquals(CollectionState.STARTED, controller.setEnabled(true))
            assertEquals(SensingService::class.java.name, startedService())
            assertTrue(settings.enabled.first())

            assertEquals(CollectionState.STOPPED, controller.setEnabled(false))
            assertEquals(SensingService::class.java.name, stoppedService())
            assertFalse(settings.enabled.first())
        }

    @Test
    fun withoutPermissionsTheToggleIsKeptButNothingStarts() =
        runBlocking {
            shadowOf(app).denyPermissions(*permissions.requested.toTypedArray())

            assertEquals(CollectionState.NEEDS_PERMISSIONS, controller.setEnabled(true))

            assertNull(startedService())
            assertTrue(settings.enabled.first())
        }

    @Test
    fun serviceCollectsInTheForegroundUntilTheToggleGoesOff() {
        grantPermissions()
        runBlocking { settings.setEnabled(true) }

        val serviceController = Robolectric.buildService(SensingService::class.java).create().startCommand(0, 1)
        val service = serviceController.get()

        val notification = checkNotNull(shadowOf(service).lastForegroundNotification)
        assertEquals(SensingNotification.ID, shadowOf(service).lastForegroundNotificationId)
        assertEquals("Thelpy zbiera dane z zegarka", notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertNull(notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        awaitUntil("trackers collecting") { fakeTrackers.collectors.value == 1 }

        runBlocking { settings.setEnabled(false) }
        awaitUntil("service stopped itself") { shadowOf(service).isStoppedBySelf }

        serviceController.destroy()
        awaitUntil("trackers stopped") { fakeTrackers.collectors.value == 0 }
    }

    @Test
    fun serviceDoesNotStartWithoutTheRequiredPermissions() {
        shadowOf(app).denyPermissions(*permissions.requested.toTypedArray())
        runBlocking { settings.setEnabled(true) }

        val service =
            Robolectric
                .buildService(SensingService::class.java)
                .create()
                .startCommand(0, 1)
                .get()

        // A refused start enters the foreground first and leaves it again, so it can never crash with "did not then
        // call startForeground()"; no exception escapes onStartCommand (it would have failed this test).
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals(SensingNotification.ID, shadowOf(service).lastForegroundNotificationId)
        assertTrue(shadowOf(service).isForegroundStopped)
        assertTrue(shadowOf(service).notificationShouldRemoved)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, fakeTrackers.collectors.value)
    }

    @Test
    fun bootRestartsTheCollectionOnlyWhenTheToggleIsOn() {
        grantPermissions()

        boot(Intent.ACTION_BOOT_COMPLETED)
        assertNull(startedService())

        runBlocking { settings.setEnabled(true) }
        boot(Intent.ACTION_BOOT_COMPLETED)
        assertEquals(SensingService::class.java.name, startedService())

        boot(Intent.ACTION_MY_PACKAGE_REPLACED)
        assertEquals(SensingService::class.java.name, startedService())

        boot(Intent.ACTION_SCREEN_ON)
        assertNull(startedService())
    }

    @Test
    fun bootWithoutPermissionsStartsNothing() {
        shadowOf(app).denyPermissions(*permissions.requested.toTypedArray())
        runBlocking { settings.setEnabled(true) }

        boot(Intent.ACTION_BOOT_COMPLETED)

        assertNull(startedService())
    }

    /** Delivers [action] to a [BootReceiver] and waits for its asynchronous restore. */
    private fun boot(action: String) {
        BootReceiver().onReceive(app, Intent(action))
        runBlocking {
            appScope.coroutineContext[Job]
                ?.children
                ?.toList()
                ?.joinAll()
        }
    }

    /** Waits (main looper idled, up to 5 s) for work on the service's background coroutines. */
    private fun awaitUntil(
        what: String,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting: $what" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(POLL_MS)
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val POLL_MS = 10L
    }
}
