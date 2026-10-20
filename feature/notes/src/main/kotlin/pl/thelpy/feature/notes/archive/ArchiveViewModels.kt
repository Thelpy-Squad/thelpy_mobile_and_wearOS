package pl.thelpy.feature.notes.archive

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.NoteSectionDef
import pl.thelpy.core.model.NoteSectionText
import pl.thelpy.feature.notes.NoteSectionUi
import pl.thelpy.feature.notes.NotesViewModel
import pl.thelpy.feature.notes.NotesViewModel.Companion.toUi
import pl.thelpy.feature.notes.archiveDate
import pl.thelpy.feature.notes.toArchiveUi
import java.time.Clock
import javax.inject.Inject

/** P26 Archiwum as its own destination: the same list as the Archiwum sub-tab of P24. Local only. */
@HiltViewModel
internal class ArchiveViewModel
    @Inject
    constructor(
        configRepository: ConfigRepository,
        notesRepository: NotesRepository,
    ) : ViewModel() {
        val uiState: StateFlow<ArchiveUiState> =
            combine(configRepository.config, notesRepository.archivedCycles) { config, cycles ->
                ArchiveUiState.Content(cycles.map { it.toArchiveUi(config) })
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArchiveUiState.Loading)
    }

/**
 * P26 detail: one archived cycle, read-only. Everything comes from the phone (the moment details of "Weź na sesję"
 * items included); nothing is sent. An unknown id or a cycle that is still active shows
 * [ArchivedCycleUiState.NotFound].
 */
@HiltViewModel
internal class ArchivedCycleViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        configRepository: ConfigRepository,
        notesRepository: NotesRepository,
        momentRepository: MomentRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val cycleId: String? = savedStateHandle[CYCLE_ID_KEY]

        val uiState: StateFlow<ArchivedCycleUiState> =
            if (cycleId == null) {
                flowOf(ArchivedCycleUiState.NotFound)
            } else {
                combine(
                    configRepository.config,
                    notesRepository.observeNote(cycleId),
                    momentRepository.moments,
                ) { config, note, moments ->
                    if (note == null || note.cycle.isActive) {
                        ArchivedCycleUiState.NotFound
                    } else {
                        ArchivedCycleUiState.Content(
                            sessionDate = note.cycle.archiveDate(config),
                            today = clock.today(),
                            shareMode = note.cycle.shareMode,
                            sections = archivedSections(config?.noteSections.orEmpty(), note, moments),
                        )
                    }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ArchivedCycleUiState.Loading)

        internal companion object {
            /** Argument of `ArchivedCycleRoute` (its property name). */
            const val CYCLE_ID_KEY: String = "cycleId"

            /**
             * What the patient wrote in the cycle: the non-blank sections in config order (sections the config no
             * longer has follow, oldest first) and the "Weź na sesję" items in "O czym chcę porozmawiać".
             */
            fun archivedSections(
                definitions: List<NoteSectionDef>,
                note: Note,
                moments: List<Moment>,
            ): List<NoteSectionUi> {
                val byKey = definitions.associateBy { it.key }
                val talk = NotesViewModel.TALK_SECTION_KEY
                val items = note.items.sortedBy { it.addedAt }.map { it.toUi(moments) }
                val written = note.sections.filter { it.text.isNotBlank() }
                val sections =
                    if (items.isNotEmpty() && written.none { it.key == talk }) {
                        // Items without text in their section still need it; dated like the first item.
                        written +
                            NoteSectionText(talk, byKey[talk]?.title.orEmpty(), "", note.items.minOf { it.addedAt })
                    } else {
                        written
                    }
                return sections
                    .sortedWith(compareBy<NoteSectionText>({ byKey[it.key]?.order ?: Int.MAX_VALUE }, { it.updatedAt }))
                    .map { section ->
                        NoteSectionUi(
                            key = section.key,
                            title = section.title.ifBlank { byKey[section.key]?.title },
                            text = section.text,
                            custom = byKey[section.key]?.custom ?: false,
                            items = if (section.key == talk) items else emptyList(),
                        )
                    }
            }
        }
    }

private const val STOP_TIMEOUT_MS = 5_000L
