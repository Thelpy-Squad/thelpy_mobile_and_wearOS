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
    fun surveyPrompt_contentDeepLinkAndPublicVersion() {
        val notification = notifier.surveyPrompt("random-2026-03-02-0")
        assertEquals(ThelpyNotifier.CHANNEL_REMINDERS, notification.channelId)
        assertEquals(
            "Jak się teraz czujesz?",
            notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString(),
        )
        assertEquals(
            "thelpy://survey/random-2026-03-02-0",
            shadowOf(notification.contentIntent).savedIntent.dataString,
        )
        assertTrue(notification.actions.isNullOrEmpty())
        assertPublicVersionWithoutContent(notification, "pobudzenie")
    }

    @Test
    fun surveyNotificationId_isOutsideTheTaskAndMomentRanges() {
        val id = ThelpyNotifier.SURVEY_NOTIFICATION_ID
        // Task ids: 2_000 … 1_001_999; moment ids: 2_000_000 … 2_999_999; the rating reminder is 1_000.
        assertEquals(1_500, id)
        assertTrue(id > ThelpyNotifier.RATING_NOTIFICATION_ID)
        assertTrue(id < 2_000)
        assertTrue(listOf("", TASK_ID, "task-1").none { ThelpyNotifier.taskNotificationId(it) == id })
        assertTrue(listOf("", MOMENT_ID, "moment-1").none { ThelpyNotifier.momentNotificationId(it) == id })
    }

    @Test
    fun surveySlots_haveTheirOwnIdsBelowTheTaskRange() {
        assertEquals(1_500, ThelpyNotifier.surveyNotificationId(SurveyPromptSlot.RANDOM))
        assertEquals(1_501, ThelpyNotifier.surveyNotificationId(SurveyPromptSlot.MODEL))
        assertTrue(ThelpyNotifier.MODEL_SURVEY_NOTIFICATION_ID < 2_000)
    }

    @Test
    fun surveyPrompt_showReplacesTheUnansweredOneAndCancelRemovesIt() {
        notifier.showSurveyPrompt("random-2026-03-02-0")
        notifier.showSurveyPrompt("random-2026-03-02-1")
        assertEquals(1, shadowOf(manager).allNotifications.size)
        notifier.cancelSurveyPrompt()
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }

    @Test
    fun surveyPrompt_randomAndModelSlotsAreTwoNotificationsWithTheirOwnDeepLinks() {
        notifier.showSurveyPrompt("random-2026-03-02-0")
        notifier.showSurveyPrompt("model-1764331230000", SurveyPromptSlot.MODEL)

        val posted = shadowOf(manager).allNotifications
        assertEquals(2, posted.size)
        assertEquals(
            setOf("thelpy://survey/random-2026-03-02-0", "thelpy://survey/model-1764331230000"),
            posted.map { shadowOf(it.contentIntent).savedIntent.dataString }.toSet(),
        )
    }

    @Test
    fun surveyPrompt_modelReplacesOnlyTheUnansweredModelOne_andCancelRemovesIt() {
        notifier.showSurveyPrompt("random-2026-03-02-0")
        notifier.showSurveyPrompt("model-1764331230000", SurveyPromptSlot.MODEL)
        notifier.showSurveyPrompt("model-1764331260000", SurveyPromptSlot.MODEL)
        assertEquals(2, shadowOf(manager).allNotifications.size)

        notifier.cancelSurveyPrompt(SurveyPromptSlot.MODEL)
        assertEquals(
            listOf("thelpy://survey/random-2026-03-02-0"),
            shadowOf(manager).allNotifications.map { shadowOf(it.contentIntent).savedIntent.dataString },
        )
    }

    @Test
    fun surveyPrompt_randomSlotKeepsTheRandomIdAndDeepLink() {
        val notification = notifier.surveyPrompt("random-2026-03-02-0")
        assertEquals(
            "thelpy://survey/random-2026-03-02-0",
            shadowOf(notification.contentIntent).savedIntent.dataString,
        )
        val explicit = notifier.surveyPrompt("random-2026-03-02-0", SurveyPromptSlot.RANDOM)
        assertEquals(
            "thelpy://survey/random-2026-03-02-0",
            shadowOf(explicit.contentIntent).savedIntent.dataString,
        )
    }

    @Test
    fun momentPrompt_contentDeepLinkAndActions() {
        val notification = notifier.momentPrompt(MOMENT_ID)
        assertEquals(ThelpyNotifier.CHANNEL_MOMENTS, notification.channelId)
        assertEquals(
            "Twoje ciało było przed chwilą bardziej spięte",
            notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString(),
        )
        assertEquals(
            "Chcesz zapisać, co się działo?",
            notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString(),
        )
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        // Information, not an alarm: no alarm category, no sound.
        assertTrue(notification.category != Notification.CATEGORY_ALARM)
        assertNull(notification.sound)
        assertEquals("thelpy://moment/$MOMENT_ID", shadowOf(notification.contentIntent).savedIntent.dataString)

        val (describe, later) = notification.actions.toList()
        assertEquals("Opisz teraz", describe.title.toString())
        val open = shadowOf(describe.actionIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, open.action)
        assertEquals("thelpy://moment/$MOMENT_ID", open.dataString)
        assertEquals(app.packageName, open.`package`)
        assertEquals("Później", later.title.toString())
        assertTrue(shadowOf(later.actionIntent).isBroadcast)
        val laterIntent = shadowOf(later.actionIntent).savedIntent
        assertEquals(MomentLaterReceiver::class.java.name, laterIntent.component?.className)
        assertEquals(MOMENT_ID, laterIntent.getStringExtra(MomentLaterReceiver.EXTRA_MOMENT_ID))
    }

    @Test
    fun momentPrompt_publicVersionHasNoContent() {
        assertPublicVersionWithoutContent(notifier.momentPrompt(MOMENT_ID), "spięte")
    }

    @Test
    fun momentPrompt_showAndCancel() {
        notifier.showMomentPrompt(MOMENT_ID)
        notifier.showTaskReminder(TASK_ID, TASK_TITLE)
        assertEquals(2, shadowOf(manager).allNotifications.size)
        notifier.cancelMomentPrompt(MOMENT_ID)
        assertEquals(listOf(ThelpyNotifier.CHANNEL_REMINDERS), shadowOf(manager).allNotifications.map { it.channelId })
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
        const val MOMENT_ID = "0b7e3c1a-2f4d-4e5a-9b6c-7d8e9f0a1b2c"
    }
}
