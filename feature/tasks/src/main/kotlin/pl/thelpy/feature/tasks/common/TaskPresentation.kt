package pl.thelpy.feature.tasks.common

import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import pl.thelpy.core.common.TaskDayStatus
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.TaskKind
import pl.thelpy.feature.tasks.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** How often a task repeats, as shown under its title. */
internal sealed interface TaskRecurrence {
    /** Recurring on all seven days: "Codziennie". */
    data object Daily : TaskRecurrence

    /** Recurring on some days: "pn, śr, pt". */
    data class Weekly(
        val days: List<DayOfWeek>,
    ) : TaskRecurrence

    /**
     * One-off: "Czeka do 5 marca" while the due date is ahead, "Jednorazowe" without a due date or once it has passed
     * (the item then carries the neutral "Czeka" tag instead).
     */
    data class Once(
        val dueDate: LocalDate?,
        val overdue: Boolean,
    ) : TaskRecurrence
}

/** Progress of a task on today's list. Overdue one-off tasks wait calmly; nothing is ever shown as late. */
internal enum class TaskProgress { Todo, Done, Waiting }

internal fun HomeworkTask.recurrence(status: TaskDayStatus): TaskRecurrence =
    when (kind) {
        TaskKind.RECURRING -> {
            if (daysOfWeek.size == DayOfWeek.entries.size) {
                TaskRecurrence.Daily
            } else {
                TaskRecurrence.Weekly(daysOfWeek.sorted())
            }
        }

        TaskKind.ONCE -> {
            TaskRecurrence.Once(dueDate, overdue = status == TaskDayStatus.WAITING)
        }
    }

internal fun TaskDayStatus.toProgress(): TaskProgress =
    when (this) {
        TaskDayStatus.DONE, TaskDayStatus.DONE_EARLIER -> TaskProgress.Done
        TaskDayStatus.WAITING -> TaskProgress.Waiting
        TaskDayStatus.DUE, TaskDayStatus.NOT_DUE -> TaskProgress.Todo
    }

/** The UI is Polish only (CLAUDE.md), so dates follow Polish rules whatever the device locale. */
private val POLISH: Locale = Locale.forLanguageTag("pl-PL")
private val DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", POLISH)
private val WEEKDAY_DAY_MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", POLISH)
private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH)

/** "5 marca". */
internal fun formatDayMonth(date: LocalDate): String = DAY_MONTH.format(date)

/** "czwartek, 5 marca". */
internal fun formatWeekdayDate(date: LocalDate): String = WEEKDAY_DAY_MONTH.format(date)

/** "21:00". */
internal fun formatTime(time: LocalTime): String = TIME.format(time)

/** "poniedziałek" (for accessibility labels). */
internal fun weekdayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, POLISH)

@Composable
internal fun recurrenceLabel(recurrence: TaskRecurrence): String =
    when (recurrence) {
        TaskRecurrence.Daily -> {
            stringResource(R.string.tasks_recurrence_daily)
        }

        is TaskRecurrence.Weekly -> {
            val names = recurrence.days.map { stringResource(shortDayName(it)) }
            names.joinToString(separator = ", ")
        }

        is TaskRecurrence.Once -> {
            val due = recurrence.dueDate
            if (due == null || recurrence.overdue) {
                stringResource(R.string.tasks_recurrence_once)
            } else {
                stringResource(R.string.task_waiting, formatDayMonth(due))
            }
        }
    }

@Composable
internal fun reminderLabel(time: LocalTime?): String? =
    time?.let { stringResource(R.string.tasks_reminder, formatTime(it)) }

@StringRes
internal fun shortDayName(day: DayOfWeek): Int =
    when (day) {
        DayOfWeek.MONDAY -> R.string.tasks_day_mon
        DayOfWeek.TUESDAY -> R.string.tasks_day_tue
        DayOfWeek.WEDNESDAY -> R.string.tasks_day_wed
        DayOfWeek.THURSDAY -> R.string.tasks_day_thu
        DayOfWeek.FRIDAY -> R.string.tasks_day_fri
        DayOfWeek.SATURDAY -> R.string.tasks_day_sat
        DayOfWeek.SUNDAY -> R.string.tasks_day_sun
    }

/**
 * Like `pluralStringResource`, but the quantity is chosen with Polish plural rules (one / few / many) even on a device
 * set to another language: the strings exist in Polish only.
 */
@Composable
internal fun polishPluralStringResource(
    @PluralsRes id: Int,
    count: Int,
    vararg formatArgs: Any,
): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources =
        remember(context, configuration) {
            val polish = Configuration(configuration).apply { setLocale(POLISH) }
            context.createConfigurationContext(polish).resources
        }
    return resources.getQuantityString(id, count, *formatArgs)
}
