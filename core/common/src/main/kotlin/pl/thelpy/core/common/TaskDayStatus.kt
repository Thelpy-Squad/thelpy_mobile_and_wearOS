package pl.thelpy.core.common

import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TaskKind
import java.time.LocalDate

/** Where a homework task stands on one business day (Europe/Warsaw), see [statusOn]. */
public enum class TaskDayStatus {
    /** To do on this day: a recurring task on one of its days, or a one-off task up to its due date. */
    DUE,

    /** Completed on this day. */
    DONE,

    /** A one-off task past its due date and not done yet: shown as "Czeka", never as an alarm. */
    WAITING,

    /** A one-off task completed on an earlier day. */
    DONE_EARLIER,

    /** Nothing to do on this day (a recurring task on another weekday, or an inactive task). */
    NOT_DUE,
    ;

    /** The task belongs to the day's homework (counted on Dziś, reminded about). */
    public val countsForDay: Boolean get() = this == DUE || this == DONE || this == WAITING
}

/**
 * Status of this task on [date] given its [completions] (others' completions are ignored).
 * - RECURRING: due when [date]'s weekday is one of [HomeworkTask.daysOfWeek]; done when completed that day (a
 *   completion on another weekday also counts as done for that day).
 * - ONCE: can be done any day until it is done; after its due date it is [TaskDayStatus.WAITING]; once completed
 *   it is [TaskDayStatus.DONE] on the completion day and [TaskDayStatus.DONE_EARLIER] afterwards.
 */
public fun HomeworkTask.statusOn(
    date: LocalDate,
    completions: Collection<TaskCompletion>,
): TaskDayStatus {
    val own = completions.filter { it.taskId == id }
    return when {
        own.any { it.date == date } -> TaskDayStatus.DONE
        kind == TaskKind.ONCE && own.any { it.date.isBefore(date) } -> TaskDayStatus.DONE_EARLIER
        !active -> TaskDayStatus.NOT_DUE
        kind == TaskKind.RECURRING -> if (date.dayOfWeek in daysOfWeek) TaskDayStatus.DUE else TaskDayStatus.NOT_DUE
        dueDate?.let { date.isAfter(it) } == true -> TaskDayStatus.WAITING
        else -> TaskDayStatus.DUE
    }
}
