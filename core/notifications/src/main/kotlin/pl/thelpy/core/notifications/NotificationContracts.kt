package pl.thelpy.core.notifications

import kotlinx.coroutines.CoroutineDispatcher
import pl.thelpy.core.common.IoDispatcher

/**
 * The notification action "Zrobione" (P23). Declared here, implemented in `:core:data` (records today's completion
 * through the outbox), bound in `:app` (CLAUDE.md "Upward calls go through interfaces").
 */
public fun interface TaskDoneHandler {
    /** Marks [taskId] done for today; does nothing if it is already done today or no longer exists. */
    public suspend fun markDone(taskId: String)
}

/**
 * Plans the reminders from local data. Declared here for the receivers (alarm, boot), implemented in `:core:data`,
 * bound in `:app`.
 */
public interface ReminderCoordinator {
    /** Computes the next reminder and sets the alarm for it (or cancels the alarm when nothing is planned). */
    public suspend fun reschedule()

    /** The alarm went off: shows the reminders that are due now and still relevant, then plans the next one. */
    public suspend fun onAlarm()
}

/**
 * How the receivers of this module reach the app's bindings. Deliberately not an `@EntryPoint` here (library tests
 * and other components would need the bindings): `:app` declares an `@EntryPoint @InstallIn(SingletonComponent::class)`
 * interface extending this one.
 */
public interface NotificationsEntryPoint {
    public fun taskDoneHandler(): TaskDoneHandler

    public fun reminderCoordinator(): ReminderCoordinator

    public fun thelpyNotifier(): ThelpyNotifier

    /** Where the receivers run their (main-safe) work after `goAsync()`. */
    @IoDispatcher
    public fun ioDispatcher(): CoroutineDispatcher
}
