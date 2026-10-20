package pl.thelpy.core.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Notification content (SPEC §11, P23): channels, lock-screen public version without content, actions, deep links. */
@RunWith(AndroidJUnit4::class)
class ThelpyNotifierTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val notifier = ThelpyNotifier(app)
    private val manager: NotificationManager = app.getSystemService(NotificationManager::class.java)

    @Before
    fun grantPermission() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun channels_remindersDefault_momentsLowAndSilent() {
        notifier.ensureChannels()
        val reminders = manager.getNotificationChannel(ThelpyNotifier.CHANNEL_REMINDERS)
        assertEquals("Przypomnienia", reminders.name)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, reminders.importance)
        assertEquals(Notification.VISIBILITY_PRIVATE, reminders.lockscreenVisibility)
        val moments = manager.getNotificationChannel(ThelpyNotifier.CHANNEL_MOMENTS)
        assertEquals("Momenty", moments.name)
        assertEquals(NotificationManager.IMPORTANCE_LOW, moments.importance)
        assertNull(moments.sound)
    }

    @Test
    fun taskReminder_content() {
        val notification = notifier.taskReminder(TASK_ID, TASK_TITLE)
        assertEquals(ThelpyNotifier.CHANNEL_REMINDERS, notification.channelId)
        assertEquals("Zadanie na dziś", notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals(TASK_TITLE, notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals(Notification.CATEGORY_REMINDER, notification.category)

        val open = shadowOf(notification.contentIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, open.action)
        assertEquals("thelpy://task/$TASK_ID", open.dataString)
        assertEquals(app.packageName, open.`package`)
    }

    @Test
    fun taskReminder_publicVersionHasNoContent() {
        assertPublicVersionWithoutContent(notifier.taskReminder(TASK_ID, TASK_TITLE), TASK_TITLE)
    }

    @Test
    fun taskReminder_doneActionTargetsTheReceiverWithTheTask() {
        val action = notifier.taskReminder(TASK_ID, TASK_TITLE).actions.single()
        assertEquals("Zrobione", action.title.toString())
        val intent = shadowOf(action.actionIntent).savedIntent
        assertTrue(shadowOf(action.actionIntent).isBroadcast)
        assertEquals(TaskDoneReceiver::class.java.name, intent.component?.className)
        assertEquals(TaskDoneReceiver.ACTION_TASK_DONE, intent.action)
        assertEquals(TASK_ID, intent.getStringExtra(TaskDoneReceiver.EXTRA_TASK_ID))
    }

    @Test
    fun ratingReminder_contentAndPublicVersion() {
        val notification = notifier.ratingReminder()
        assertEquals("Jak minął dzień?", notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals("thelpy://rating", shadowOf(notification.contentIntent).savedIntent.dataString)
        assertTrue(notification.actions.isNullOrEmpty())
        assertPublicVersionWithoutContent(notification, "ocenę dnia")
    }

    @Test
    fun show_postsAndCancelRemoves() {
        notifier.showTaskReminder(TASK_ID, TASK_TITLE)
        notifier.showRatingReminder()
        assertEquals(2, shadowOf(manager).allNotifications.size)
        notifier.cancelTaskReminder(TASK_ID)
        assertEquals(1, shadowOf(manager).allNotifications.size)
        notifier.cancelAll()
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }

    @Test
    fun withoutPermission_nothingIsPosted() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(notifier.canPost())
        notifier.showTaskReminder(TASK_ID, TASK_TITLE)
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }

    @Test
    fun doneAction_marksTheTaskAndRemovesTheNotification() =
        runTest {
            notifier.showTaskReminder(TASK_ID, TASK_TITLE)
            val marked = mutableListOf<String>()
            handleTaskDone(TASK_ID, { marked += it }, notifier)
            assertEquals(listOf(TASK_ID), marked)
            assertTrue(shadowOf(manager).allNotifications.isEmpty())
        }

    @Test
    fun doneAction_removesTheNotificationEvenIfMarkingFails() =
        runTest {
            notifier.showTaskReminder(TASK_ID, TASK_TITLE)
            val result = runCatching { handleTaskDone(TASK_ID, { error("database") }, notifier) }
            assertTrue(result.isFailure)
            assertTrue(shadowOf(manager).allNotifications.isEmpty())
        }

    private fun assertPublicVersionWithoutContent(
        notification: Notification,
        privateText: String,
    ) {
        val public = notification.publicVersion
        assertNotNull(public)
        assertEquals("Thelpy", public.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals("Masz chwilę?", public.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        val shown = public.extras.keySet().map { public.extras.get(it).toString() }
        assertTrue(shown.none { it.contains(privateText) })
        assertNull(public.contentIntent)
        assertTrue(public.actions.isNullOrEmpty())
    }

    private companion object {
        const val TASK_ID = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01"
        const val TASK_TITLE = "Oddech 4-7-8"
    }
}
