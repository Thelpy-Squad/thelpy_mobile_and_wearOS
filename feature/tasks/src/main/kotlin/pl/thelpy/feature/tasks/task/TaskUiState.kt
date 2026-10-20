package pl.thelpy.feature.tasks.task

import pl.thelpy.feature.tasks.common.TaskRecurrence
import java.time.LocalDate
import java.time.LocalTime

/** State of P22 Zadanie. */
internal sealed interface TaskUiState {
    data object Loading : TaskUiState

    /** The task is no longer in the therapist's list (changed on refresh) or the id is unknown. */
    data object NotFound : TaskUiState

    /**
     * "todo" ([done] is `null`: note field + "Zrobione") or "done today" ([done] set). [readOnly] after the therapy
     * has ended: nothing can be marked any more.
     */
    data class Content(
        val title: String,
        val description: String,
        val recurrence: TaskRecurrence,
        val reminderTime: LocalTime?,
        val week: List<WeekDay>,
        val done: TaskDone?,
        val note: String,
        val saving: Boolean,
        val readOnly: Boolean,
    ) : TaskUiState {
        val canComplete: Boolean get() = done == null && !readOnly && !saving
    }
}

/** One dot of "W tym tygodniu" (Monday–Sunday of the current week). */
internal data class WeekDay(
    val date: LocalDate,
    val status: WeekDayStatus,
    val isToday: Boolean,
)

internal enum class WeekDayStatus {
    /** A completion on that day. */
    Done,

    /** Planned for that day (recurring weekday or the due date of a one-off task), not done. */
    Planned,

    /** Nothing planned. */
    Free,
}

/** The completion shown instead of the button: today's for a recurring task, the latest for a one-off task. */
internal data class TaskDone(
    val date: LocalDate,
    val today: Boolean,
    val note: String?,
)

internal sealed interface TaskEvent {
    data class NoteChanged(
        val text: String,
    ) : TaskEvent

    data object MarkDone : TaskEvent

    data object Back : TaskEvent

    data object OpenHelp : TaskEvent

    data object OpenProfile : TaskEvent
}

internal sealed interface TaskEffect {
    data object SaveFailed : TaskEffect
}
