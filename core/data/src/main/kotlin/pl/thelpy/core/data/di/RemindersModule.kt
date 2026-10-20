package pl.thelpy.core.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import pl.thelpy.core.data.notifications.DefaultReminders
import pl.thelpy.core.data.notifications.Reminders
import pl.thelpy.core.data.repository.LocalDataEraser

/**
 * Reminders (T-042). The upward interfaces of `:core:notifications` (`TaskDoneHandler`, `ReminderCoordinator`) are
 * implemented here ([DefaultReminders], `CompletingTaskDoneHandler`) and bound in `:app`.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface RemindersModule {
    @Binds
    fun reminders(impl: DefaultReminders): Reminders

    /** Delete-all cancels the alarm and removes our notifications. */
    @Binds
    @IntoSet
    fun remindersEraser(impl: DefaultReminders): LocalDataEraser
}
