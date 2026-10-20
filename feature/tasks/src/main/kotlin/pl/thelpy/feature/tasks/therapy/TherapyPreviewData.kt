package pl.thelpy.feature.tasks.therapy

import pl.thelpy.feature.tasks.common.TaskProgress
import pl.thelpy.feature.tasks.common.TaskRecurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Persona P-27 states of P21 (SPEC §9.2) for previews and screenshot tests; Monday 2026-03-02. */
internal object TherapyPreviewData {
    private val session =
        TherapySession(
            date = LocalDate.of(2026, 3, 5),
            time = LocalTime.of(17, 0),
            daysUntil = 3,
            viewToday = false,
            therapistName = "Marta Wiśniewska",
        )

    private val breathing =
        TherapyTask(
            id = "t-breathing",
            title = "Oddech 4-7-8",
            recurrence = TaskRecurrence.Daily,
            reminderTime = LocalTime.of(21, 0),
            progress = TaskProgress.Todo,
        )
    private val sayNo =
        TherapyTask(
            id = "t-say-no",
            title = "Zapisz jedną sytuację, w której udało się powiedzieć „nie”",
            recurrence = TaskRecurrence.Once(LocalDate.of(2026, 3, 5), overdue = false),
            reminderTime = null,
            progress = TaskProgress.Todo,
        )
    private val walk =
        TherapyTask(
            id = "t-walk",
            title = "Spacer bez telefonu",
            recurrence = TaskRecurrence.Weekly(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
            reminderTime = null,
            progress = TaskProgress.Done,
        )

    val inProgress: TherapyUiState.Content =
        TherapyUiState.Content(
            session = session,
            tasks = listOf(breathing, sayNo, walk),
            dueToday = 3,
            doneToday = 1,
            readOnly = false,
        )

    val allDone: TherapyUiState.Content =
        inProgress.copy(
            tasks = inProgress.tasks.map { it.copy(progress = TaskProgress.Done) },
            doneToday = 3,
        )

    /** A one-off task after its due date waits calmly ("Czeka"). */
    val waiting: TherapyUiState.Content =
        inProgress.copy(
            tasks =
                listOf(
                    sayNo.copy(
                        recurrence = TaskRecurrence.Once(LocalDate.of(2026, 2, 26), overdue = true),
                        progress = TaskProgress.Waiting,
                    ),
                    breathing,
                    walk,
                ),
        )

    val empty: TherapyUiState.Empty = TherapyUiState.Empty(session = session, readOnly = false)
}
