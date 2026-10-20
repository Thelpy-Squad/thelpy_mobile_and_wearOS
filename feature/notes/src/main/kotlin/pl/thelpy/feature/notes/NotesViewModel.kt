package pl.thelpy.feature.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.NoteCycle
import pl.thelpy.core.model.NoteItem
import pl.thelpy.core.model.NoteSectionDef
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Clock
import javax.inject.Inject

/**
 * P24: the private note of the active cycle (local only), the Momenty sub-tab and the archive list.
 *
 * Typing updates an in-memory draft at once and is saved 500 ms after the last keystroke of a section (or right away
 * when the screen is hidden). Opening the screen makes sure an active cycle exists ([NoteCycleSync]).
 */
@HiltViewModel
internal class NotesViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        configRepository: ConfigRepository,
        private val notesRepository: NotesRepository,
        momentRepository: MomentRepository,
        private val noteCycleSync: NoteCycleSync,
        private val clock: Clock,
    ) : ViewModel() {
        private val drafts = MutableStateFlow(Drafts())
        private val pendingSaves = mutableMapOf<String, PendingSave>()

        private val notesInput: Flow<NotesInput> =
            combine(
                configRepository.config,
                notesRepository.activeNote,
                notesRepository.archivedCycles,
                momentRepository.moments,
            ) { config, note, archived, moments -> NotesInput(config, note, archived, moments) }

        val uiState: StateFlow<NotesUiState> =
            combine(
                notesInput,
                drafts,
                savedStateHandle.getStateFlow<String?>(TAB_KEY, null),
            ) { input, drafts, requestedTab -> content(input, drafts, requestedTab) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), NotesUiState.Loading)

        init {
            syncCycle()
        }

        fun onEvent(event: NotesEvent) {
            when (event) {
                NotesEvent.Opened -> syncCycle()
                NotesEvent.Hidden -> flushPendingSaves()
                is NotesEvent.TabSelected -> savedStateHandle[TAB_KEY] = event.tab.name
                is NotesEvent.SectionChanged -> editSection(event)
            }
        }

        private fun syncCycle() {
            viewModelScope.launch { noteCycleSync.syncNow() }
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

        override fun onCleared() {
            flushPendingSaves()
            super.onCleared()
        }

        private fun content(
            input: NotesInput,
            drafts: Drafts,
            requestedTab: String?,
        ): NotesUiState {
            val config = input.config
            val note = input.note
            val tabs = tabsFor(config?.widgets)
            val selected = tabs.firstOrNull { it.name == requestedTab } ?: tabs.first()
            // A draft belongs to the cycle it was typed in; after a new cycle starts the stored (empty) text wins.
            val cycleId = note?.cycle?.id
            val texts = if (drafts.cycleId == null || drafts.cycleId == cycleId) drafts.texts else emptyMap()
            return NotesUiState.Content(
                cycleId = cycleId,
                tabs = tabs,
                selectedTab = selected,
                sections = sections(config?.noteSections.orEmpty(), note, texts, input.moments),
                archive = input.archived.map { it.toArchiveUi(config) },
                today = clock.today(),
                readOnly = config?.therapyStatus == TherapyStatus.ENDED,
            )
        }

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
