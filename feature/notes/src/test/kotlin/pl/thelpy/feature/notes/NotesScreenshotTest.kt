package pl.thelpy.feature.notes

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/** Roborazzi baselines for P24 (SPEC §5.2: empty, in progress, with items) plus the archive list and P32 read-only. */
@RunWith(AndroidJUnit4::class)
class NotesScreenshotTest {
    @Test
    fun p24_notes_empty() = notes("p24_notes_empty", NotesPreviewData.empty)

    @Test
    fun p24_notes_in_progress() = notes("p24_notes_in_progress", NotesPreviewData.inProgress)

    @Test
    fun p24_notes_with_items() = notes("p24_notes_with_items", NotesPreviewData.withItems)

    @Test
    fun p24_notes_read_only() = notes("p24_notes_read_only", NotesPreviewData.readOnly)

    @Test
    fun p24_archive_list() = notes("p24_archive_list", NotesPreviewData.archive)

    @Test
    fun p24_archive_empty() = notes("p24_archive_empty", NotesPreviewData.archiveEmpty)

    @Test
    fun p24_notes_session_day() = notes("p24_notes_session_day", NotesPreviewData.sessionDay)

    @Test
    fun p25_session_day_sheet() =
        captureAllVariants("p25_session_day_sheet") {
            ThelpyTheme { SessionDaySheetContent(sheet = NotesPreviewData.sessionSheet, onChoose = {}) }
        }

    @Test
    fun p25_session_day_sheet_local() =
        captureAllVariants("p25_session_day_sheet_local") {
            ThelpyTheme { SessionDaySheetContent(sheet = NotesPreviewData.sessionSheetLocal, onChoose = {}) }
        }

    private fun notes(
        name: String,
        state: NotesUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme {
            NotesScreen(
                state = state,
                onEvent = {},
                onOpenHelp = {},
                onOpenProfile = {},
                onOpenArchivedCycle = {},
                onOpenSessionPreview = {},
                momentsContent = {},
            )
        }
    }
}
