package pl.thelpy.feature.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.NoteItem
import pl.thelpy.core.model.NoteSectionDef
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Clock
import javax.inject.Inject

/**
 * P24: the private note of the active cycle (local only), the Momenty sub-tab and the archive list; on session day
 * also P25 and the one outbound path of notes ("Pokaż w widoku sesji", SPEC §7.1).
 *
 * Typing updates an in-memory draft at once and is saved 500 ms after the last keystroke of a section (or right away
 * when the screen is hidden, or before sharing). Each open re-checks the cycle ([NoteCycleSync]: archive at session
 * start) and shows P25 once per session, before it starts, until a choice is made.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList") // One handler per event; one dependency per data source.
internal class NotesViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        private val configRepository: ConfigRepository,
        private val notesRepository: NotesRepository,
        momentRepository: MomentRepository,
        private val settingsRepository: SettingsRepository,
        private val noteCycleSync: NoteCycleSync,
        private val clock: Clock,
    ) : ViewModel() {
        private val calendar = SessionCalendar(clock)
        private val drafts = MutableStateFlow(Drafts())
        private val pendingSaves = mutableMapOf<String, PendingSave>()
        private val sheet = MutableStateFlow(SheetState())
        private val effects = Channel<NotesEffect>(Channel.BUFFERED)
        val effect: Flow<NotesEffect> = effects.receiveAsFlow()

        private val notesInput: Flow<NotesInput> =
            combine(
                configRepository.config,
                notesRepository.activeNote,
                notesRepository.archivedCycles,
                momentRepository.moments,
            ) { config, note, archived, moments -> NotesInput(config, note, archived, moments) }

        private val localState: Flow<LocalState> =
            combine(
                drafts,
                savedStateHandle.getStateFlow<String?>(TAB_KEY, null),
                sheet,
            ) { drafts, requestedTab, sheet -> LocalState(drafts, requestedTab, sheet) }

        val uiState: StateFlow<NotesUiState> =
            combine(notesInput, localState, ::content)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), NotesUiState.Loading)

        init {
            onOpened()
        }

        fun onEvent(event: NotesEvent) {
            when (event) {
                NotesEvent.Opened -> onOpened()
                NotesEvent.Hidden -> flushPendingSaves()
                is NotesEvent.TabSelected -> savedStateHandle[TAB_KEY] = event.tab.name
                is NotesEvent.SectionChanged -> editSection(event)
                NotesEvent.OpenSessionSheet -> sheet.value = SheetState(visible = true)
                NotesEvent.DismissSessionSheet -> sheet.value = SheetState()
                is NotesEvent.SessionChoice -> choose(event.mode)
            }
        }

        /** Re-checks the cycle, then shows P25 if today is a session day and it was not shown for this session. */
        private fun onOpened() {
            viewModelScope.launch {
                val cycle = noteCycleSync.syncNow()
                val config = configRepository.config.first() ?: return@launch
                val day = sessionDayFor(config, cycle.shareMode) ?: return@launch
                val shownFor = settingsRepository.settings.first().sessionDaySheetShownFor
                if (cycle.shareMode != NoteShareMode.NONE || shownFor == day.sessionId) return@launch
                settingsRepository.update { it.copy(sessionDaySheetShownFor = day.sessionId) }
                sheet.value = SheetState(visible = true)
            }
        }

        private fun choose(mode: NoteShareMode) {
            val content = uiState.value as? NotesUiState.Content
            val day = content?.sessionDay
            val cycleId = content?.cycleId
            if (day == null || cycleId == null || sheet.value.sharing) return
            when (mode) {
                NoteShareMode.SHARED -> {
                    share(cycleId, day.sessionId)
                }

                NoteShareMode.AT_SESSION, NoteShareMode.PRIVATE -> {
                    sheet.value = SheetState()
                    viewModelScope.launch { notesRepository.setShareMode(cycleId, mode) }
                }

                NoteShareMode.NONE -> {
                    Unit
                }
            }
        }

        /** The only outbound note data: what the patient wrote and took to the session, on explicit choice. */
        private fun share(
            cycleId: String,
            sessionId: String,
        ) {
            sheet.value = SheetState(visible = true, sharing = true)
            viewModelScope.launch {
                savePendingNow()
                val result = notesRepository.share(cycleId, sessionId)
                val failure = result.exceptionOrNull()
                sheet.value = if (failure == null) SheetState() else SheetState(visible = true)
                effects.send(
                    when (failure) {
                        null -> NotesEffect.Shared
                        is AppError.NotSessionDay -> NotesEffect.ShareNotSessionDay
                        else -> NotesEffect.ShareFailed
                    },
                )
            }
        }

        /** Today's session before its start, for a note that can be edited (else `null`: no card, no sheet). */
        private fun sessionDayFor(
            config: PatientConfig,
            shareMode: NoteShareMode,
        ): SessionDayUi? {
            val editable = config.therapyStatus != TherapyStatus.ENDED && NotesTab.NOTE in tabsFor(config.widgets)
            val session =
                calendar.sessionOn(config.sessions)?.takeIf { editable && clock.instant().isBefore(it.startsAt) }
            return session?.let { SessionDayUi(it.id, it.startsAt.atZone(WARSAW_ZONE).toLocalTime(), shareMode) }
        }

        private fun editSection(event: NotesEvent.SectionChanged) {
            val content = uiState.value as? NotesUiState.Content ?: return
            if (content.readOnly) return
            val text = event.text.take(SECTION_LIMIT)
            drafts.update { current ->
                if (current.cycleId == content.cycleId) {
                    current.copy(texts = current.texts + (event.key to text))
                } else {
                    Drafts(content.cycleId, mapOf(event.key to text))
                }
            }
            pendingSaves.remove(event.key)?.job?.cancel()
            val save = PendingSave(event.title, text)
            save.job =
                viewModelScope.launch {
                    delay(AUTOSAVE_DELAY_MS)
                    pendingSaves.remove(event.key)
                    notesRepository.saveSection(event.key, save.title, save.text)
                }
            pendingSaves[event.key] = save
        }

        /** Saves what is still waiting for the debounce; runs to completion even if the ViewModel is cleared. */
        private fun flushPendingSaves() {
            val pending = pendingSaves.toMap()
            pendingSaves.clear()
            pending.forEach { (key, save) ->
                save.job?.cancel()
                viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    withContext(NonCancellable) { notesRepository.saveSection(key, save.title, save.text) }
                }
            }
        }

        /** Saves the pending edits before the note is shared, so the payload has what the patient sees. */
        private suspend fun savePendingNow() {
            val pending = pendingSaves.toMap()
            pendingSaves.clear()
            pending.forEach { (key, save) ->
                save.job?.cancel()
                notesRepository.saveSection(key, save.title, save.text)
            }
        }

        override fun onCleared() {
            flushPendingSaves()
            super.onCleared()
        }

        private fun content(
            input: NotesInput,
            local: LocalState,
        ): NotesUiState {
            val config = input.config
            val note = input.note
            val tabs = tabsFor(config?.widgets)
            val selected = tabs.firstOrNull { it.name == local.requestedTab } ?: tabs.first()
            // A draft belongs to the cycle it was typed in; after a new cycle starts the stored (empty) text wins.
            val cycleId = note?.cycle?.id
            val drafts = local.drafts
            val texts = if (drafts.cycleId == null || drafts.cycleId == cycleId) drafts.texts else emptyMap()
            val sessionDay = if (config != null && note != null) sessionDayFor(config, note.cycle.shareMode) else null
            return NotesUiState.Content(
                cycleId = cycleId,
                tabs = tabs,
                selectedTab = selected,
                sections = sections(config?.noteSections.orEmpty(), note, texts, input.moments),
                archive = input.archived.map { it.toArchiveUi(config) },
                today = clock.today(),
                readOnly = config?.therapyStatus == TherapyStatus.ENDED,
                sessionDay = sessionDay,
                sessionSheet =
                    if (sessionDay != null && local.sheet.visible) {
                        SessionSheetUi(sessionDay.startsAt, local.sheet.sharing)
                    } else {
                        null
                    },
            )
        }

        private data class SheetState(
            val visible: Boolean = false,
            val sharing: Boolean = false,
        )

        private data class LocalState(
            val drafts: Drafts,
            val requestedTab: String?,
            val sheet: SheetState,
        )

        private class PendingSave(
            val title: String,
            val text: String,
        ) {
            var job: Job? = null
        }

        private data class Drafts(
            val cycleId: String? = null,
            val texts: Map<String, String> = emptyMap(),
        )

        private data class NotesInput(
            val config: PatientConfig?,
            val note: Note?,
            val archived: List<NoteCycle>,
            val moments: List<Moment>,
        )

        internal companion object {
            /** `SavedStateHandle` key of the selected sub-tab ([NotesTab] name). */
            const val TAB_KEY: String = "notes_tab"

            /** Section key that collects the "Weź na sesję" items ("O czym chcę porozmawiać"). */
            const val TALK_SECTION_KEY: String = "talk"

            /** Debounce of the autosave (PLAN T-050). */
            const val AUTOSAVE_DELAY_MS: Long = 500L

            /** Characters per section; a generous bound so a shared note stays a reasonable size. */
            const val SECTION_LIMIT: Int = 5_000
            private const val STOP_TIMEOUT_MS = 5_000L

            /** SPEC §5.2 P24 defaults when the config has no note sections (titles come from strings). */
            val DEFAULT_SECTION_KEYS: List<String> = listOf("week", "feelings", TALK_SECTION_KEY)

            fun tabsFor(widgets: Set<WidgetType>?): List<NotesTab> {
                if (widgets == null) return listOf(NotesTab.NOTE, NotesTab.ARCHIVE)
                val tabs =
                    buildList {
                        if (WidgetType.NOTES in widgets) add(NotesTab.NOTE)
                        if (WidgetType.MOMENTS in widgets) add(NotesTab.MOMENTS)
                        if (WidgetType.NOTES in widgets) add(NotesTab.ARCHIVE)
                    }
                return tabs.ifEmpty { listOf(NotesTab.NOTE, NotesTab.ARCHIVE) }
            }

            fun sections(
                definitions: List<NoteSectionDef>,
                note: Note?,
                drafts: Map<String, String>,
                moments: List<Moment>,
            ): List<NoteSectionUi> {
                val stored = note?.sections.orEmpty().associateBy { it.key }
                val sections =
                    if (definitions.isEmpty()) {
                        DEFAULT_SECTION_KEYS.map { key -> NoteSectionUi(key, title = null, text = "", custom = false) }
                    } else {
                        definitions.sortedBy { it.order }.map { NoteSectionUi(it.key, it.title, "", it.custom) }
                    }.map { section ->
                        section.copy(text = drafts[section.key] ?: stored[section.key]?.text.orEmpty())
                    }
                val items =
                    note
                        ?.items
                        .orEmpty()
                        .sortedBy { it.addedAt }
                        .map { it.toUi(moments) }
                if (items.isEmpty()) return sections
                val target =
                    sections.indexOfFirst { it.key == TALK_SECTION_KEY }.takeIf { it >= 0 } ?: sections.lastIndex
                return sections.mapIndexed { index, section ->
                    if (index ==
                        target
                    ) {
                        section.copy(items = items)
                    } else {
                        section
                    }
                }
            }

            private fun NoteItem.toUi(moments: List<Moment>): NoteItemUi {
                val moment = momentId?.let { id -> moments.firstOrNull { it.id == id } }
                val startedAt = moment?.startedAt?.atZone(WARSAW_ZONE)
                return NoteItemUi(
                    id = id,
                    kind = kind,
                    label = label,
                    momentDate = startedAt?.toLocalDate(),
                    momentTime = startedAt?.toLocalTime(),
                    momentDescription = moment?.description,
                )
            }

            private fun NoteCycle.toArchiveUi(config: PatientConfig?): ArchivedCycleUi {
                val session = config?.sessions?.firstOrNull { it.id == sessionId }
                val date = session?.startsAt?.warsawDate() ?: (archivedAt ?: startedAt).warsawDate()
                return ArchivedCycleUi(id = id, sessionDate = date)
            }
        }
    }
