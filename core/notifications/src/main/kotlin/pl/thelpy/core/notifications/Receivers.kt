package pl.thelpy.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * Receivers of this module (all `exported="false"`, SPEC §12). Not `@AndroidEntryPoint`: the bindings come from
 * [NotificationsEntryPoint], implemented by the app's component. Each one finishes its work inside `goAsync()`.
 */

/** P23 action "Zrobione": marks the task done for today and removes the notification. */
public class TaskDoneReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val taskId = intent.getStringExtra(EXTRA_TASK_ID)
        if (intent.action != ACTION_TASK_DONE || taskId.isNullOrBlank()) return
        val entryPoint = context.notificationsEntryPoint()
        runAsync(entryPoint) { handleTaskDone(taskId, entryPoint.taskDoneHandler(), entryPoint.thelpyNotifier()) }
    }

    internal companion object {
        const val ACTION_TASK_DONE = "pl.thelpy.core.notifications.TASK_DONE"
        const val EXTRA_TASK_ID = "taskId"
    }
}

/** P15 action "Później": only removes the notification; the moment stays "Do opisu" in P17. */
public class MomentLaterReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val momentId = intent.getStringExtra(EXTRA_MOMENT_ID)
        if (intent.action != ACTION_LATER || momentId.isNullOrBlank()) return
        context.notificationsEntryPoint().thelpyNotifier().cancelMomentPrompt(momentId)
    }

    internal companion object {
        const val ACTION_LATER = "pl.thelpy.core.notifications.MOMENT_LATER"
        const val EXTRA_MOMENT_ID = "momentId"
    }
}

/** The inexact reminder alarm of [ReminderAlarm]. */
public class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_REMINDER) return
        val entryPoint = context.notificationsEntryPoint()
        runAsync(entryPoint) { entryPoint.reminderCoordinator().onAlarm() }
    }

    internal companion object {
        const val ACTION_REMINDER = "pl.thelpy.core.notifications.REMINDER"
    }
}

/** Alarms do not survive a reboot: plan the next reminder again. */
public class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val entryPoint = context.notificationsEntryPoint()
        runAsync(entryPoint) { entryPoint.reminderCoordinator().reschedule() }
    }
}

/** The notification disappears even when the task was already done (e.g. checked in the app meanwhile). */
internal suspend fun handleTaskDone(
    taskId: String,
    handler: TaskDoneHandler,
    notifier: ThelpyNotifier,
) {
    try {
        handler.markDone(taskId)
    } finally {
        notifier.cancelTaskReminder(taskId)
    }
}

private fun Context.notificationsEntryPoint(): NotificationsEntryPoint =
    EntryPoints.get(applicationContext, NotificationsEntryPoint::class.java)

/** Runs [block] off the main thread while the broadcast is kept alive; a failure never crashes the app. */
@Suppress("TooGenericExceptionCaught") // A failed reminder or completion must not crash the app process.
private fun BroadcastReceiver.runAsync(
    entryPoint: NotificationsEntryPoint,
    block: suspend () -> Unit,
) {
    val pending = goAsync()
    CoroutineScope(entryPoint.ioDispatcher()).launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Nothing to show: the next app start or alarm plans the reminders again.
        } finally {
            pending.finish()
        }
    }
}
