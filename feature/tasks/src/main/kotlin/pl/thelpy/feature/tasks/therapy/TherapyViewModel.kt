package pl.thelpy.feature.tasks.therapy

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
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.common.TaskDayStatus
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.statusOn
import pl.thelpy.core.common.today
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.feature.tasks.common.TaskProgress
import pl.thelpy.feature.tasks.common.recurrence
import pl.thelpy.feature.tasks.common.toProgress
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/**
 * P21 Terapia: the session card and the therapist's homework with today's progress ([statusOn]). Checking a task
 * records a completion for today (outbox → `SyncWorker`); a completion cannot be taken back (it may already be on the
 * server), so checking a done task does nothing. The task list is refreshed once when the screen opens.
 */
@HiltViewModel
internal class TherapyViewModel
    @Inject
    constructor(
        configRepository: ConfigRepository,
        private val taskRepository: TaskRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val today: LocalDate = clock.today()
        private val sessionCalendar = SessionCalendar(clock)
        private val completing = MutableStateFlow<Set<String>>(emptySet())
        private val effectChannel = Channel<TherapyEffect>(Channel.BUFFERED)

        val effects: Flow<TherapyEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<TherapyUiState> =
            combine(
                configRepository.config,
                taskRepository.tasks,
                taskRepository.observeCompletions(today.minusDays(COMPLETION_LOOKBACK_DAYS), today),
            ) { config, tasks, completions -> build(config, tasks, completions) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TherapyUiState.Loading)

        init {
            // Offline-first: the cached list is shown at once; a failed refresh keeps it.
            viewModelScope.launch { taskRepository.refresh() }
        }

        fun onEvent(event: TherapyEvent) {
            when (event) {
                is TherapyEvent.ToggleTask -> {
                    complete(event.taskId)
                }

                // Navigation is handled by the route.
                is TherapyEvent.OpenTask, TherapyEvent.OpenSessionPreview, TherapyEvent.OpenHelp,
                TherapyEvent.OpenProfile,
                -> {
                    Unit
                }
            }
        }

        private fun complete(taskId: String) {
            val content = uiState.value as? TherapyUiState.Content
            val checkable =
                content?.takeUnless { it.readOnly }?.tasks?.firstOrNull { it.id == taskId }?.progress?.let {
                    it != TaskProgress.Done
                } == true
            if (!checkable || taskId in completing.value) return
            completing.update { it + taskId }
            viewModelScope.launch {
                runCatching { taskRepository.complete(taskId, today) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        effectChannel.send(TherapyEffect.SaveFailed)
                    }
                completing.update { it - taskId }
            }
        }

        private fun build(
            config: PatientConfig?,
            tasks: List<HomeworkTask>,
            completions: List<TaskCompletion>,
        ): TherapyUiState {
            val readOnly = config?.therapyStatus == TherapyStatus.ENDED
            val session = if (config == null || readOnly) null else session(config)
            if (tasks.isEmpty()) return TherapyUiState.Empty(session = session, readOnly = readOnly)
            val rows =
                tasks
                    .map { task -> task to task.statusOn(today, completions) }
                    .sortedBy { (_, status) -> ORDER.indexOf(status) }
                    .map { (task, status) ->
                        TherapyTask(
                            id = task.id,
                            title = task.title,
                            recurrence = task.recurrence(status),
                            reminderTime = task.reminderTime,
                            progress = status.toProgress(),
                        )
                    }
            val statuses = tasks.map { it.statusOn(today, completions) }
            return TherapyUiState.Content(
                session = session,
                tasks = rows,
                dueToday = statuses.count { it.countsForDay },
                doneToday = statuses.count { it == TaskDayStatus.DONE },
                readOnly = readOnly,
            )
        }

        private fun session(config: PatientConfig): TherapySession? {
            val todaySession = sessionCalendar.sessionOn(config.sessions, today)
            val session = todaySession ?: sessionCalendar.nextSession(config.sessions) ?: return null
            val date = session.startsAt.warsawDate()
            return TherapySession(
                date = date,
                time = session.startsAt.atZone(WARSAW_ZONE).toLocalTime(),
                daysUntil = ChronoUnit.DAYS.between(today, date),
                viewToday = todaySession != null,
                therapistName = config.therapistName,
            )
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L

            /** Enough history to know whether a one-off task was done on an earlier day. */
            const val COMPLETION_LOOKBACK_DAYS = 60L

            /** Today's work first, then what is done, then tasks for other days. */
            val ORDER =
                listOf(
                    TaskDayStatus.DUE,
                    TaskDayStatus.WAITING,
                    TaskDayStatus.DONE,
                    TaskDayStatus.DONE_EARLIER,
                    TaskDayStatus.NOT_DUE,
                )
        }
    }
