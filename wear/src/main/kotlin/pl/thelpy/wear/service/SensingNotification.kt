package pl.thelpy.wear.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import pl.thelpy.wear.MainActivity
import pl.thelpy.wear.R

/**
 * The sensing service's ongoing notification (W-009): "Thelpy zbiera dane z zegarka", never any value. On the watch
 * it is also an Ongoing Activity (watch face / recents icon) that opens the app. Low importance: no sound, no
 * vibration.
 */
internal object SensingNotification {
    const val ID: Int = 1
    const val CHANNEL_ID: String = "sensing"

    fun build(context: Context): Notification {
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.sensing_channel_name))
                .setShowBadge(false)
                .build(),
        )
        val openApp =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val text = context.getString(R.string.sensing_notification_text)
        val builder =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_sensing)
                .setContentTitle(text)
                .setContentIntent(openApp)
                .setOngoing(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        OngoingActivity
            .Builder(context, ID, builder)
            .setStaticIcon(R.drawable.ic_sensing)
            .setTouchIntent(openApp)
            .setStatus(Status.Builder().addTemplate(text).build())
            .build()
            .apply(context)
        return builder.build()
    }
}
