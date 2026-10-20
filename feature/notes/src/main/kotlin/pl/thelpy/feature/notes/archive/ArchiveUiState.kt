package pl.thelpy.feature.notes.archive

import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.feature.notes.ArchivedCycleUi
import pl.thelpy.feature.notes.NoteSectionUi
import java.time.LocalDate

/** P26 Archiwum (list). */
internal sealed interface ArchiveUiState {
    data object Loading : ArchiveUiState

    /** [cycles] most recently archived first; empty shows the empty state. */
    data class Content(
        val cycles: List<ArchivedCycleUi>,
    ) : ArchiveUiState
}

/** P26 detail of one archived cycle. */
internal sealed interface ArchivedCycleUiState {
    data object Loading : ArchivedCycleUiState

    /** No archived cycle with this id (e.g. after delete-all). */
    data object NotFound : ArchivedCycleUiState

    /**
     * @property sessionDate the session that ended the cycle.
     * @property shareMode what the patient chose on session day ([NoteShareMode.SHARED]: the therapist saw it).
     * @property sections what was written, empty when the note stayed blank.
     */
    data class Content(
        val sessionDate: LocalDate,
        val today: LocalDate,
        val shareMode: NoteShareMode,
        val sections: List<NoteSectionUi>,
    ) : ArchivedCycleUiState
}
