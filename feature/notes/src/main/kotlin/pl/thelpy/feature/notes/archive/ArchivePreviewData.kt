package pl.thelpy.feature.notes.archive

import pl.thelpy.core.model.NoteItemKind
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.feature.notes.ArchivedCycleUi
import pl.thelpy.feature.notes.NoteItemUi
import pl.thelpy.feature.notes.NoteSectionUi
import java.time.LocalDate
import java.time.LocalTime

/** Persona P-27 states of P26 for previews and screenshots. */
internal object ArchivePreviewData {
    private val today: LocalDate = LocalDate.of(2026, 3, 6)

    val list: ArchiveUiState.Content =
        ArchiveUiState.Content(
            listOf(
                ArchivedCycleUi("cycle-1", LocalDate.of(2026, 3, 5)),
                ArchivedCycleUi("cycle-0", LocalDate.of(2026, 2, 26)),
            ),
        )

    val empty: ArchiveUiState.Content = ArchiveUiState.Content(emptyList())

    val cycle: ArchivedCycleUiState.Content =
        ArchivedCycleUiState.Content(
            sessionDate = LocalDate.of(2026, 3, 5),
            today = today,
            shareMode = NoteShareMode.SHARED,
            sections =
                listOf(
                    NoteSectionUi(
                        "week",
                        "Co się wydarzyło w tym tygodniu",
                        "Dużo pracy, mało snu. W sobotę spacer z siostrą.",
                        custom = false,
                    ),
                    NoteSectionUi(
                        "talk",
                        "O czym chcę porozmawiać",
                        "Jak mówić „nie” w pracy.",
                        custom = false,
                        items =
                            listOf(
                                NoteItemUi(
                                    id = "item-1",
                                    kind = NoteItemKind.MOMENT,
                                    label = "Moment z 3 marca",
                                    momentDate = LocalDate.of(2026, 3, 3),
                                    momentTime = LocalTime.of(9, 12),
                                    momentDescription = "Telefon od szefa",
                                ),
                                NoteItemUi(id = "item-2", kind = NoteItemKind.FEELING, label = "Niepokój"),
                            ),
                    ),
                ),
        )

    val cycleEmpty: ArchivedCycleUiState.Content =
        cycle.copy(shareMode = NoteShareMode.PRIVATE, sections = emptyList())
}
