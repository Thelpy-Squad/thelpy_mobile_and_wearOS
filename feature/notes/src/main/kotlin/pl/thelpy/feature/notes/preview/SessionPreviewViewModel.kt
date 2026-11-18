package pl.thelpy.feature.notes.preview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.SharedNotePayload
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * P27 "Co zobaczy terapeuta": a local preview of what leaves the phone for the next session, built from the same
 * sources as the uploads — the moment bucket rows (`MomentRepository.observeBuckets`, the rows the moment-stats upload
 * sends, only with the moment-counter consent), the task completions of the period, and the shared-note payload
 * (`NotesRepository.buildSharePayload`) only when the patient chose "Pokaż w widoku sesji". Nothing is sent from here.
 *
 * The period is the current cycle by day: from the day of the previous session (or the day the cycle started when there
 * was none) to today. Opening re-checks the cycle first ([NoteCycleSync]), so after a session started the preview is
 * already about the next one.
 */
@HiltViewModel
@Suppress("LongParameterList") // One dependency per data source of the preview.
internal class SessionPreviewViewModel
    @Inject
    constructor(
        private val configRepository: ConfigRepository,
        private val notesRepository: NotesRepository,
        private val momentRepository: MomentRepository,
        private val taskRepository: TaskRepository,
        private val settingsRepository: SettingsRepository,
        private val noteCycleSync: NoteCycleSync,
        private val clock: Clock,
    ) : ViewModel() {
        private val calendar = SessionCalendar(clock)
        private val synced = MutableStateFlow(false)

        @OptIn(ExperimentalCoroutinesApi::class)
        val uiState: StateFlow<SessionPreviewUiState> =
            synced
                .flatMapLatest { ready -> if (ready) content() else flowOf(SessionPreviewUiState.Loading) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SessionPreviewUiState.Loading)

        init {
            viewModelScope.launch {
                noteCycleSync.syncNow()
                synced.value = true
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        private fun content(): Flow<SessionPreviewUiState> =
            combine(
                configRepository.config,
                notesRepository.activeNote,
                settingsRepository.settings.map { it.consents.momentCounters }.distinctUntilChanged(),
            ) { config, note, countersConsent -> Basis(config, note, countersConsent, period(config, note)) }
                .distinctUntilChanged()
                .flatMapLatest { basis ->
                    combine(
                        momentRepository.observeBuckets(basis.from, basis.to),
                        taskRepository.tasks,
                        taskRepository.observeCompletions(basis.from, basis.to),
                        sharedPayload(basis.note),
                    ) { buckets, tasks, completions, payload -> basis.toContent(buckets, tasks, completions, payload) }
                }

        /** The payload "Pokaż w widoku sesji" sent (and would send again), `null` while the note is not shared. */
        private fun sharedPayload(note: Note?): Flow<SharedNotePayload?> {
            val cycle = note?.cycle
            return if (cycle != null && cycle.shareMode == NoteShareMode.SHARED) {
                flow { emit(notesRepository.buildSharePayload(cycle.id)) }
            } else {
                flowOf(null)
            }
        }

        private fun period(
            config: PatientConfig?,
            note: Note?,
        ): Pair<LocalDate, LocalDate> {
            val today = clock.today()
            val start =
                calendar.previousSession(config?.sessions.orEmpty())?.startsAt?.warsawDate()
                    ?: note?.cycle?.startedAt?.warsawDate()
                    ?: today
            return minOf(start, today) to today
        }

        private fun Basis.toContent(
            buckets: List<MomentBucket>,
            tasks: List<HomeworkTask>,
            completions: List<TaskCompletion>,
            payload: SharedNotePayload?,
        ): SessionPreviewUiState.Content {
            val widgets = config?.widgets.orEmpty()
            return SessionPreviewUiState.Content(
                today = clock.today(),
                schedule =
                    if (config?.therapyStatus == TherapyStatus.ENDED) {
                        PreviewSchedule.Ended
                    } else {
                        schedule(calendar.nextSession(config?.sessions.orEmpty()))
                    },
                from = from,
                to = to,
                moments =
                    when {
                        WidgetType.MOMENTS !in widgets -> null
                        !countersConsent -> PreviewMoments.NotSent
                        else -> PreviewMoments.Sent(buckets.filter { it.count > 0 })
                    },
                tasks = if (WidgetType.HOMEWORK in widgets) previewTasks(tasks, completions) else null,
                note =
                    when {
                        WidgetType.NOTES !in widgets -> {
                            null
                        }

                        payload != null -> {
                            PreviewNote.Shared(payload)
                        }

                        else -> {
                            PreviewNote.NotShared(
                                mode = note?.cycle?.shareMode ?: NoteShareMode.NONE,
                                sharingAvailable = notesRepository.sharingAvailable,
                            )
                        }
                    },
            )
        }

        private fun schedule(next: Session?): PreviewSchedule {
            val startsAt = next?.startsAt?.atZone(WARSAW_ZONE) ?: return PreviewSchedule.None
            return if (startsAt.toLocalDate() == clock.today()) {
                PreviewSchedule.Today(startsAt.toLocalTime())
            } else {
                PreviewSchedule.Upcoming(startsAt.toLocalDate(), startsAt.toLocalTime())
            }
        }

        private data class Basis(
            val config: PatientConfig?,
            val note: Note?,
            val countersConsent: Boolean,
            val period: Pair<LocalDate, LocalDate>,
        ) {
            val from: LocalDate get() = period.first
            val to: LocalDate get() = period.second
        }

        internal companion object {
            private const val STOP_TIMEOUT_MS = 5_000L

            /**
             * Active tasks in config order with their completions of the period (oldest first), then completions of
             * tasks no longer listed (they were sent too).
             */
            fun previewTasks(
                tasks: List<HomeworkTask>,
                completions: List<TaskCompletion>,
            ): List<PreviewTaskUi> {
                val byTask = completions.sortedBy { it.date }.groupBy { it.taskId }
                val known = tasks.map { PreviewTaskUi(it.id, it.title, byTask[it.id].orEmpty()) }
                val ids = tasks.map { it.id }.toSet()
                val unknown =
                    byTask.filterKeys { it !in ids }.map { (taskId, list) -> PreviewTaskUi(taskId, null, list) }
                return known + unknown
            }
        }
    }
