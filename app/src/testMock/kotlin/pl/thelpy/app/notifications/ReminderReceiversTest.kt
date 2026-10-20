package pl.thelpy.app.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.notifications.BootReceiver
import pl.thelpy.core.notifications.ReminderAlarmReceiver
import pl.thelpy.core.notifications.TaskDoneReceiver
import pl.thelpy.core.notifications.ThelpyNotifier
import java.time.Clock
import javax.inject.Inject

/**
 * T-042 on the real app graph (mock flavor): the P23 action "Zrobione" goes through the manifest receiver of
 * `:core:notifications`, the `TaskDoneHandler` bound in `:app` and the outbox of `:core:data`; BOOT_COMPLETED plans the
 * next reminder again.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class ReminderReceiversTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var configRepository: ConfigRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var taskRepository: TaskRepository

    @Inject
    lateinit var notifier: ThelpyNotifier

    @Inject
    lateinit var clock: Clock

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Before
    fun setUp() {
        hiltRule.inject()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            configRepository.refresh().getOrThrow()
            taskRepository.refresh().getOrThrow()
        }
    }

    @Test
    fun doneAction_marksTheTaskDoneForToday_andRemovesTheNotification() {
        notifier.showTaskReminder(BREATHING_ID, "Oddech 4-7-8")
        val action =
            notifications.allNotifications
                .single()
                .actions
                .single()
        assertEquals("Zrobione", action.title.toString())

        action.actionIntent.send()
        shadowOf(Looper.getMainLooper()).idle()

        val completion =
            runBlocking {
                withTimeout(TIMEOUT_MS) {
                    taskRepository.observeCompletionsForTask(BREATHING_ID).first { it.isNotEmpty() }.single()
                }
            }
        assertEquals(clock.today(), completion.date)
        awaitTrue { notifications.allNotifications.isEmpty() }
    }

    @Test
    fun bootCompleted_plansTheNextReminder() {
        runBlocking { settingsRepository.update { it.copy(consents = it.consents.copy(notifications = true)) } }
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(app.packageName))
        shadowOf(Looper.getMainLooper()).idle()

        awaitTrue { alarms.peekNextScheduledAlarm() != null }
        assertNotNull(alarms.peekNextScheduledAlarm())
    }

    @Test
    fun receiversAreNotExported() {
        listOf(TaskDoneReceiver::class.java, ReminderAlarmReceiver::class.java, BootReceiver::class.java).forEach {
            val info = app.packageManager.getReceiverInfo(ComponentName(app, it), 0)
            assertFalse(it.simpleName, info.exported)
        }
    }

    private fun awaitTrue(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TIMEOUT_MS * NANOS_PER_MS
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(POLL_MS)
        }
        assertTrue(condition())
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val POLL_MS = 20L
        const val NANOS_PER_MS = 1_000_000L
        const val BREATHING_ID = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01"
    }
}
