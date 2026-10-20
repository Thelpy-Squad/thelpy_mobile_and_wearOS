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
 * "Thelpy · Masz chwilę?", so the lock screen never shows content. Taps open deep links of `MainActivity`.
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

        private fun reminderBuilder(): NotificationCompat.Builder =
            NotificationCompat
                .Builder(context, CHANNEL_REMINDERS)
                .setSmallIcon(R.drawable.ic_notification)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion(CHANNEL_REMINDERS))
                .setAutoCancel(true)

        /** What the lock screen shows instead of the content (SPEC §11). */
        private fun publicVersion(channel: String): Notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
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
            internal const val RATING_NOTIFICATION_ID = 1_000
            private const val TASK_NOTIFICATION_BASE = 2_000
            private const val TASK_NOTIFICATION_RANGE = 1_000_000

            /** Stable per task, so a new reminder replaces the previous one and "Zrobione" can cancel it. */
            internal fun taskNotificationId(taskId: String): Int =
                TASK_NOTIFICATION_BASE + Math.floorMod(taskId.hashCode(), TASK_NOTIFICATION_RANGE)
        }
    }
