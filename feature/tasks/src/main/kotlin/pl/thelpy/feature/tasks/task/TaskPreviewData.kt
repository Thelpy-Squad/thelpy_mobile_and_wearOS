package pl.thelpy.feature.tasks.task

import pl.thelpy.feature.tasks.common.TaskRecurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Persona P-27 "Oddech 4-7-8" (SPEC §9.2) on Wednesday 2026-03-04, for previews and screenshot tests. */
internal object TaskPreviewData {
    private val monday: LocalDate = LocalDate.of(2026, 3, 2)
    private val wednesday: LocalDate = monday.plusDays(2)

    private fun week(doneDays: Set<Long>): List<WeekDay> =
        DayOfWeek.entries.indices.map { index ->
            val offset = index.toLong()
            val date = monday.plusDays(offset)
            WeekDay(
                date = date,
                status = if (offset in doneDays) WeekDayStatus.Done else WeekDayStatus.Planned,
                isToday = date == wednesday,
            )
        }

    val todo: TaskUiState.Content =
        TaskUiState.Content(
            title = "Oddech 4-7-8",
            description = "Wieczorem, przed snem, 3 rundy.",
            recurrence = TaskRecurrence.Daily,
            reminderTime = LocalTime.of(21, 0),
            week = week(doneDays = setOf(0L, 1L)),
            done = null,
            note = "",
            saving = false,
            readOnly = false,
        )

    val doneToday: TaskUiState.Content =
        todo.copy(
            week = week(doneDays = setOf(0L, 1L, 2L)),
            done = TaskDone(date = wednesday, today = true, note = "Druga runda była spokojniejsza."),
        )
}
