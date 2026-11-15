package pl.thelpy.feature.notes

import pl.thelpy.core.model.NoteItemKind
import pl.thelpy.core.model.NoteShareMode
import java.time.LocalDate
import java.time.LocalTime

/** Persona P-27 states of P24 for previews and screenshots (SPEC §9.2 sections). */
internal object NotesPreviewData {
    val today: LocalDate = LocalDate.of(2026, 3, 2)

    private val tabs = listOf(NotesTab.NOTE, NotesTab.MOMENTS, NotesTab.ARCHIVE)

    private val sectionsEmpty: List<NoteSectionUi> =
        listOf(
            NoteSectionUi("week", "Co się wydarzyło w tym tygodniu", "", custom = false),
            NoteSectionUi("feelings", "Jakie uczucia były obecne", "", custom = false),
            NoteSectionUi("talk", "O czym chcę porozmawiać", "", custom = false),
            NoteSectionUi("breathing", "Jak poszło ćwiczenie oddechu", "", custom = true),
        )

    val empty: NotesUiState.Content =
        NotesUiState.Content(
            cycleId = "cycle-1",
            tabs = tabs,
            selectedTab = NotesTab.NOTE,
            sections = sectionsEmpty,
            archive = emptyList(),
            today = today,
        )

    val inProgress: NotesUiState.Content =
        empty.copy(
            sections =
                sectionsEmpty.map { section ->
                    when (section.key) {
                        "week" -> section.copy(text = "Dużo pracy, mało snu. W sobotę spacer z siostrą.")
                        "breathing" -> section.copy(text = "Trzy wieczory z rzędu, potem przerwa.")
                        else -> section
                    }
                },
        )

    val withItems: NotesUiState.Content =
        inProgress.copy(
            sections =
                inProgress.sections.map { section ->
                    if (section.key == "talk") {
                        section.copy(
                            text = "Jak mówić o granicach w pracy.",
                            items =
                                listOf(
                                    NoteItemUi(
                                        id = "item-1",
                                        kind = NoteItemKind.MOMENT,
                                        label = "Moment z zegarka",
                                        momentDate = today.minusDays(6),
                                        momentTime = LocalTime.of(9, 12),
                                        momentDescription = "Telefon od szefa",
                                    ),
                                    NoteItemUi(id = "item-2", kind = NoteItemKind.FEELING, label = "niepokój"),
                                ),
                        )
                    } else {
                        section
                    }
                },
        )

    val archive: NotesUiState.Content =
        empty.copy(
            selectedTab = NotesTab.ARCHIVE,
            archive =
                listOf(
                    ArchivedCycleUi("cycle-0", LocalDate.of(2026, 2, 26)),
                    ArchivedCycleUi("cycle-00", LocalDate.of(2026, 2, 19)),
                ),
        )

    val archiveEmpty: NotesUiState.Content = empty.copy(selectedTab = NotesTab.ARCHIVE)

    val readOnly: NotesUiState.Content = withItems.copy(readOnly = true)

    /** Thursday before the session: the session-day card above the note (T-052). */
    val sessionDay: NotesUiState.Content =
        withItems.copy(sessionDay = SessionDayUi("session-1", LocalTime.of(17, 0), NoteShareMode.NONE))

    val sessionSheet: SessionSheetUi = SessionSheetUi(startsAt = LocalTime.of(17, 0))

    /** P25 while the backend has no shared-note endpoint (D-096). */
    val sessionSheetLocal: SessionSheetUi = sessionSheet.copy(sharingAvailable = false)
}
