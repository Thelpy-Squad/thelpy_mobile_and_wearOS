package pl.thelpy.feature.tasks.therapy

import pl.thelpy.feature.tasks.common.TaskProgress
import pl.thelpy.feature.tasks.common.TaskRecurrence
import java.time.LocalDate
import java.time.LocalTime

/** State of P21 Terapia. */
internal sealed interface TherapyUiState {
    data object Loading : TherapyUiState

    /**
     * The homework list: today's tasks first (to do, waiting, done), then the rest. [readOnly] after the therapy has
     * ended (P32): nothing can be checked any more.
     */
    data class Content(
        val session: TherapySession?,
        val tasks: List<TherapyTask>,
        val dueToday: Int,
        val doneToday: Int,
        val readOnly: Boolean,
    ) : TherapyUiState {
        /** Every task of today is done ("all done" state). */
        val allDoneToday: Boolean get() = dueToday > 0 && doneToday == dueToday
    }

    /** No homework from the therapist (EmptyState); the session card is still shown. */
    data class Empty(
        val session: TherapySession?,
        val readOnly: Boolean,
    ) : TherapyUiState
}

/** One row of "Zadania domowe". */
internal data class TherapyTask(
    val id: String,
    val title: String,
    val recurrence: TaskRecurrence,
    val reminderTime: LocalTime?,
    val progress: TaskProgress,
)

/** The session card: today's session on session day, otherwise the next one. */
internal data class TherapySession(
    val date: LocalDate,
    val time: LocalTime,
    /** Calendar days from today (0 = today). */
    val daysUntil: Long,
    val viewToday: Boolean,
    val therapistName: String,
)

internal sealed interface TherapyEvent {
    data class ToggleTask(
        val taskId: String,
    ) : TherapyEvent

    data class OpenTask(
        val taskId: String,
    ) : TherapyEvent

    data object OpenSessionPreview : TherapyEvent

    data object OpenHelp : TherapyEvent

    data object OpenProfile : TherapyEvent
}

internal sealed interface TherapyEffect {
    data object SaveFailed : TherapyEffect
}
