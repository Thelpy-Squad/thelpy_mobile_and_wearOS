package pl.thelpy.feature.tasks.task

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.statusOn
import pl.thelpy.core.common.today
import pl.thelpy.core.common.weekStart
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TaskKind
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.feature.tasks.common.recurrence
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * P22: one task with this week's completions. "Zrobione" records a completion for today with the optional note
 * (outbox → `SyncWorker`; the note is sent to the therapist with the completion, the screen says so).
 */
@HiltViewModel
internal class TaskViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        configRepository: ConfigRepository,
        private val taskRepository: TaskRepository,
        private val clock: Clock,
    ) : ViewModel() {
        /** Route argument of `TaskRoute(taskId)` (type-safe navigation stores it by property name). */
        private val taskId: String = savedStateHandle.get<String>(TASK_ID_KEY).orEmpty()
        private val today: LocalDate = clock.today()
        private val note = MutableStateFlow("")
        private val saving = MutableStateFlow(false)
        private val effectChannel = Channel<TaskEffect>(Channel.BUFFERED)

        val effects: Flow<TaskEffect> = effectChannel.receiveAsFlow()

        private val task: Flow<HomeworkTask?> =
            if (taskId.isEmpty()) flowOf(null) else taskRepository.observeTask(taskId)

        private val completions: Flow<List<TaskCompletion>> =
            if (taskId.isEmpty()) flowOf(emptyList()) else taskRepository.observeCompletionsForTask(taskId)

        private val readOnly: Flow<Boolean> = configRepository.config.map { it?.therapyStatus == TherapyStatus.ENDED }

        val uiState: StateFlow<TaskUiState> =
            combine(task, completions, readOnly, note, saving) { task, completions, readOnly, note, saving ->
                if (task == null || !task.active) {
                    TaskUiState.NotFound
                } else {
                    TaskUiState.Content(
                        title = task.title,
                        description = task.description,
                        recurrence = task.recurrence(task.statusOn(today, completions)),
                        reminderTime = task.reminderTime,
                        week = week(task, completions),
                        done = done(task, completions),
                        note = note,
                        saving = saving,
                        readOnly = readOnly,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TaskUiState.Loading)

        fun onEvent(event: TaskEvent) {
            when (event) {
                is TaskEvent.NoteChanged -> {
                    if (!saving.value) note.value = event.text.take(NOTE_LIMIT)
                }

                TaskEvent.MarkDone -> {
                    markDone()
                }

                // Navigation is handled by the route.
                TaskEvent.Back, TaskEvent.OpenHelp, TaskEvent.OpenProfile -> {
                    Unit
                }
            }
        }

        private fun markDone() {
            val content = uiState.value as? TaskUiState.Content ?: return
            if (!content.canComplete) return
            saving.value = true
            viewModelScope.launch {
                runCatching { taskRepository.complete(taskId, today, note.value) }
                    .onSuccess { note.value = "" }
                    .onFailure {
                        if (it is CancellationException) throw it
                        effectChannel.send(TaskEffect.SaveFailed)
                    }
                saving.value = false
            }
        }

        private fun week(
            task: HomeworkTask,
            completions: List<TaskCompletion>,
        ): List<WeekDay> {
            val doneDates = completions.map { it.date }.toSet()
            val monday = weekStart(today)
            return (0L until DAYS_IN_WEEK).map { offset ->
                val date = monday.plusDays(offset)
                val planned =
                    when (task.kind) {
                        TaskKind.RECURRING -> date.dayOfWeek in task.daysOfWeek
                        TaskKind.ONCE -> date == task.dueDate
                    }
                val status =
                    when {
                        date in doneDates -> WeekDayStatus.Done
                        planned -> WeekDayStatus.Planned
                        else -> WeekDayStatus.Free
                    }
                WeekDay(date = date, status = status, isToday = date == today)
            }
        }

        private fun done(
            task: HomeworkTask,
            completions: List<TaskCompletion>,
        ): TaskDone? {
            val completion =
                when (task.kind) {
                    TaskKind.RECURRING -> completions.firstOrNull { it.date == today }
                    TaskKind.ONCE -> completions.filter { !it.date.isAfter(today) }.maxByOrNull { it.date }
                }
            return completion?.let { TaskDone(date = it.date, today = it.date == today, note = it.note) }
        }

        internal companion object {
            const val TASK_ID_KEY = "taskId"
            const val NOTE_LIMIT = 500
            private const val STOP_TIMEOUT_MS = 5_000L
            private const val DAYS_IN_WEEK = 7L
        }
    }
