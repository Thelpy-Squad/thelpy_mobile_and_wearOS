package pl.thelpy.core.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One inexact alarm for the next reminder (SPEC §11: no exact alarms, so no `SCHEDULE_EXACT_ALARM`). When it fires,
 * [ReminderAlarmReceiver] asks the [ReminderCoordinator] to show what is due and to set the next one. Alarms are
 * cleared by a reboot; [BootReceiver] plans them again.
 *
 * The only state kept here is the time the last alarm was handled (no content), so a late alarm shows each reminder
 * once.
 */
@Singleton
public class ReminderAlarm
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)
        private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

        /** Replaces the alarm: it fires at [at] or within [WINDOW_MS] after it. */
        public fun scheduleAt(at: Instant) {
            alarmManager.setWindow(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), WINDOW_MS, pendingIntent())
        }

        public fun cancel() {
            alarmManager.cancel(pendingIntent())
        }

        /** When the last alarm was handled; `null` before the first one. */
        public val lastHandled: Instant?
            get() = preferences.getLong(KEY_LAST_HANDLED, NONE).takeIf { it != NONE }?.let(Instant::ofEpochMilli)

        public fun markHandled(at: Instant) {
            preferences.edit { putLong(KEY_LAST_HANDLED, at.toEpochMilli()) }
        }

        /** Delete-all: no alarm and no remembered time. */
        public fun clear() {
            cancel()
            preferences.edit { clear() }
        }

        private fun pendingIntent(): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                Intent(context, ReminderAlarmReceiver::class.java).setAction(ReminderAlarmReceiver.ACTION_REMINDER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        public companion object {
            /** How late the system may deliver the alarm (inexact window). */
            public const val WINDOW_MS: Long = 10L * 60L * 1_000L
            private const val REQUEST_CODE = 1
            private const val PREFERENCES = "thelpy_reminders"
            private const val KEY_LAST_HANDLED = "last_handled"
            private const val NONE = -1L
        }
    }
