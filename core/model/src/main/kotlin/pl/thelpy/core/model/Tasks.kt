package pl.thelpy.core.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

public enum class TaskKind { ONCE, RECURRING }

/** Homework defined by the therapist (`GET /patient/tasks`). */
public data class HomeworkTask(
    val id: String,
    val title: String,
    val description: String,
    val kind: TaskKind,
    /** Days a [TaskKind.RECURRING] task is due; empty for [TaskKind.ONCE]. */
    val daysOfWeek: Set<DayOfWeek>,
    /** Due date of a [TaskKind.ONCE] task. */
    val dueDate: LocalDate?,
    val reminderTime: LocalTime?,
    val active: Boolean,
)

/** A completion recorded on the phone and uploaded through the outbox ([id] is a client-generated UUID). */
public data class TaskCompletion(
    val id: String,
    val taskId: String,
    val date: LocalDate,
    val note: String?,
)
