package pl.thelpy.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.core.data.notifications.CompletingTaskDoneHandler
import pl.thelpy.core.data.notifications.DefaultReminders
import pl.thelpy.core.notifications.NotificationsEntryPoint
import pl.thelpy.core.notifications.ReminderCoordinator
import pl.thelpy.core.notifications.TaskDoneHandler

/**
 * Upward interfaces of `:core:notifications` implemented in `:core:data` (CLAUDE.md "Architecture"): the "Zrobione"
 * action and the reminder planning used by the alarm and boot receivers.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface NotificationsModule {
    @Binds
    fun taskDoneHandler(impl: CompletingTaskDoneHandler): TaskDoneHandler

    @Binds
    fun reminderCoordinator(impl: DefaultReminders): ReminderCoordinator
}

/** Lets the receivers of `:core:notifications` (not `@AndroidEntryPoint`) reach these bindings. */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AppNotificationsEntryPoint : NotificationsEntryPoint
