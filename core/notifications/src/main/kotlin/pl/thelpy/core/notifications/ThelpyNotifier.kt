package pl.thelpy.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds and posts Thelpy's notifications (SPEC §11): channels `reminders` ("Przypomnienia", default importance) and
 * `moments` ("Momenty", low, silent). Every notification is `VISIBILITY_PRIVATE` with a public version that says only
 * "Thelpy · Masz chwilę?", so the lock screen never shows content. Taps open deep links of `MainActivity`. Moment
 * prompts describe the body neutrally (stress is information, not an alarm): no alarm category, no sound, no red.
 */
@Singleton
@Suppress("TooManyFunctions") // Show and cancel per notification kind, plus their builders.
public class ThelpyNotifier
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val manager = NotificationManagerCompat.from(context)

        /** Creates (or updates the names of) both channels; cheap and idempotent. */
        public fun ensureChannels() {
            val reminders =
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    context.getString(R.string.notifications_channel_reminders),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.notifications_channel_reminders_description)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                }
            val moments =
                NotificationChannel(
                    CHANNEL_MOMENTS,
                    context.getString(R.string.notifications_channel_moments),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.notifications_channel_moments_description)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    setSound(null, null)
                    enableVibration(false)
                }
            manager.createNotificationChannels(listOf(reminders, moments))
        }

        /** The system allows us to post (permission on API 33+, app notifications not blocked). */
        public fun canPost(): Boolean {
            val permitted =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            return permitted && manager.areNotificationsEnabled()
        }

        /** Daily wellbeing reminder; opens the rating flow (`thelpy://rating`). */
        public fun showRatingReminder() {
            post(RATING_NOTIFICATION_ID, ratingReminder())
        }

        /** P23: task reminder with the "Zrobione" action; opens P22 (`thelpy://task/{id}`). */
        public fun showTaskReminder(
            taskId: String,
            title: String,
        ) {
            post(taskNotificationId(taskId), taskReminder(taskId, title))
        }

        public fun cancelTaskReminder(taskId: String) {
            manager.cancel(taskNotificationId(taskId))
        }

        public fun cancelRatingReminder() {
            manager.cancel(RATING_NOTIFICATION_ID)
        }

        /**
         * Arousal field test: "Jak się teraz czujesz?" on the reminders channel, opening the survey
         * (`thelpy://survey/<id>`). One fixed id per [slot], so a new prompt replaces the unanswered one of its slot.
         */
        public fun showSurveyPrompt(
            surveyId: String,
            slot: SurveyPromptSlot = SurveyPromptSlot.RANDOM,
        ) {
            post(surveyNotificationId(slot), surveyPrompt(surveyId, slot))
        }

        public fun cancelSurveyPrompt(slot: SurveyPromptSlot = SurveyPromptSlot.RANDOM) {
            manager.cancel(surveyNotificationId(slot))
        }

        /**
         * P15: "Twoje ciało było przed chwilą bardziej spięte" on the silent `moments` channel, with "Opisz teraz"
         * (opens P16, `thelpy://moment/{id}`) and "Później" (only dismisses; the moment stays "Do opisu").
         */
        public fun showMomentPrompt(momentId: String) {
            post(momentNotificationId(momentId), momentPrompt(momentId))
        }

        public fun cancelMomentPrompt(momentId: String) {
            manager.cancel(momentNotificationId(momentId))
        }

        /** Delete-all and sign-out: nothing of ours stays in the shade. */
        public fun cancelAll() {
            manager.cancelAll()
        }

        internal fun ratingReminder(): Notification =
            reminderBuilder()
                .setContentTitle(context.getString(R.string.notifications_rating_title))
                .setContentText(context.getString(R.string.notifications_rating_text))
                .setContentIntent(deepLink(RATING_DEEP_LINK, RATING_NOTIFICATION_ID))
                .build()

        internal fun surveyPrompt(
            surveyId: String,
            slot: SurveyPromptSlot = SurveyPromptSlot.RANDOM,
        ): Notification =
            reminderBuilder()
                .setContentTitle(context.getString(R.string.notifications_survey_title))
                .setContentText(context.getString(R.string.notifications_survey_text))
                .setContentIntent(deepLink("$SURVEY_DEEP_LINK/${Uri.encode(surveyId)}", surveyNotificationId(slot)))
                .build()

        internal fun taskReminder(
            taskId: String,
            title: String,
        ): Notification {
            val id = taskNotificationId(taskId)
            val done =
                PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, TaskDoneReceiver::class.java)
                        .setAction(TaskDoneReceiver.ACTION_TASK_DONE)
                        .putExtra(TaskDoneReceiver.EXTRA_TASK_ID, taskId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            return reminderBuilder()
                .setContentTitle(context.getString(R.string.notifications_task_title))
                .setContentText(title)
                .setStyle(NotificationCompat.BigTextStyle().bigText(title))
                .setContentIntent(deepLink("$TASK_DEEP_LINK/${Uri.encode(taskId)}", id))
                .addAction(0, context.getString(R.string.notifications_task_done), done)
                .build()
        }

        internal fun momentPrompt(momentId: String): Notification {
            val id = momentNotificationId(momentId)
            val describe = deepLink("$MOMENT_DEEP_LINK/${Uri.encode(momentId)}", id)
            val later =
                PendingIntent.getBroadcast(
                    context,
                    id,
                    Intent(context, MomentLaterReceiver::class.java)
                        .setAction(MomentLaterReceiver.ACTION_LATER)
                        .putExtra(MomentLaterReceiver.EXTRA_MOMENT_ID, momentId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            return NotificationCompat
                .Builder(context, CHANNEL_MOMENTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(accentColor())
                .setContentTitle(context.getString(R.string.notifications_moment_title))
                .setContentText(context.getString(R.string.notifications_moment_text))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(CHANNEL_MOMENTS))
                .setContentIntent(describe)
                .addAction(0, context.getString(R.string.notifications_moment_describe), describe)
                .addAction(0, context.getString(R.string.notifications_moment_later), later)
                .setAutoCancel(true)
                .build()
        }

        private fun reminderBuilder(): NotificationCompat.Builder =
            NotificationCompat
                .Builder(context, CHANNEL_REMINDERS)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(accentColor())
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(CHANNEL_REMINDERS))
                .setAutoCancel(true)

        /** `primary` token of the current theme (resource `notification_accent`): calm, never red. */
        private fun accentColor(): Int = ContextCompat.getColor(context, R.color.notification_accent)

        /** What the lock screen shows instead of the content (SPEC §11). */
        private fun publicVersion(channel: String): Notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(accentColor())
                .setContentTitle(context.getString(R.string.notifications_public_title))
                .setContentText(context.getString(R.string.notifications_public_text))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()

        /** `ACTION_VIEW` on our own package only: resolves to `MainActivity`'s deep link filter, never another app. */
        private fun deepLink(
            uri: String,
            requestCode: Int,
        ): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode,
                Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                    .setPackage(context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        // canPost() is checked by every caller; lint cannot see through it.
        @SuppressLint("MissingPermission")
        private fun post(
            id: Int,
            notification: Notification,
        ) {
            if (!canPost()) return
            ensureChannels()
            manager.notify(id, notification)
        }

        public companion object {
            public const val CHANNEL_REMINDERS: String = "reminders"
            public const val CHANNEL_MOMENTS: String = "moments"
            internal const val RATING_DEEP_LINK = "thelpy://rating"
            internal const val TASK_DEEP_LINK = "thelpy://task"
            internal const val MOMENT_DEEP_LINK = "thelpy://moment"
            internal const val SURVEY_DEEP_LINK = "thelpy://survey"
            internal const val RATING_NOTIFICATION_ID = 1_000

            /**
             * Between the rating reminder (1_000) and the task range (2_000 …), so it never collides with either. The
             * MODEL slot takes the id after it, still below the task range.
             */
            internal const val SURVEY_NOTIFICATION_ID = 1_500
            internal const val MODEL_SURVEY_NOTIFICATION_ID = 1_501
            private const val TASK_NOTIFICATION_BASE = 2_000
            private const val MOMENT_NOTIFICATION_BASE = 2_000_000
            private const val NOTIFICATION_RANGE = 1_000_000

            /** The notification id of a survey slot; the same id is the request code of that slot's deep link. */
            internal fun surveyNotificationId(slot: SurveyPromptSlot): Int =
                when (slot) {
                    SurveyPromptSlot.RANDOM -> SURVEY_NOTIFICATION_ID
                    SurveyPromptSlot.MODEL -> MODEL_SURVEY_NOTIFICATION_ID
                }

            /** Stable per task, so a new reminder replaces the previous one and "Zrobione" can cancel it. */
            internal fun taskNotificationId(taskId: String): Int =
                TASK_NOTIFICATION_BASE + Math.floorMod(taskId.hashCode(), NOTIFICATION_RANGE)

            /** Stable per moment and disjoint from the task ids, so "Później" can cancel exactly this one. */
            internal fun momentNotificationId(momentId: String): Int =
                MOMENT_NOTIFICATION_BASE + Math.floorMod(momentId.hashCode(), NOTIFICATION_RANGE)
        }
    }
