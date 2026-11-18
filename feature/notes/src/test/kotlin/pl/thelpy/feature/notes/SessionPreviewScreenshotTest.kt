package pl.thelpy.feature.notes

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.feature.notes.archive.ArchivePreviewData
import pl.thelpy.feature.notes.archive.ArchiveScreen
import pl.thelpy.feature.notes.archive.ArchiveUiState
import pl.thelpy.feature.notes.archive.ArchivedCycleScreen
import pl.thelpy.feature.notes.archive.ArchivedCycleUiState
import pl.thelpy.feature.notes.preview.SessionPreviewPreviewData
import pl.thelpy.feature.notes.preview.SessionPreviewScreen
import pl.thelpy.feature.notes.preview.SessionPreviewUiState

/** Roborazzi baselines for P26 (list, empty, detail) and P27 (before session day, on session day; SPEC §5.2). */
@RunWith(AndroidJUnit4::class)
class SessionPreviewScreenshotTest {
    @Test
    fun p26_archive_list() = archive("p26_archive_list", ArchivePreviewData.list)

    @Test
    fun p26_archive_empty() = archive("p26_archive_empty", ArchivePreviewData.empty)

    @Test
    fun p26_archived_cycle() = cycle("p26_archived_cycle", ArchivePreviewData.cycle)

    @Test
    fun p26_archived_cycle_empty() = cycle("p26_archived_cycle_empty", ArchivePreviewData.cycleEmpty)

    @Test
    fun p27_before_session_day() = preview("p27_before_session_day", SessionPreviewPreviewData.beforeSessionDay)

    @Test
    fun p27_before_session_day_local() =
        preview("p27_before_session_day_local", SessionPreviewPreviewData.beforeSessionDayLocal)

    @Test
    fun p27_session_day() = preview("p27_session_day", SessionPreviewPreviewData.sessionDay)

    @Test
    fun p27_counters_off() = preview("p27_counters_off", SessionPreviewPreviewData.countersOff)

    @Test
    fun p27_no_session() = preview("p27_no_session", SessionPreviewPreviewData.noSession)

    @Test
    fun p27_therapy_ended() = preview("p27_therapy_ended", SessionPreviewPreviewData.therapyEnded)

    private fun archive(
        name: String,
        state: ArchiveUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme {
            ArchiveScreen(state = state, onBack = {}, onOpenCycle = {}, onOpenHelp = {}, onOpenProfile = {})
        }
    }

    private fun cycle(
        name: String,
        state: ArchivedCycleUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme { ArchivedCycleScreen(state = state, onBack = {}, onOpenHelp = {}, onOpenProfile = {}) }
    }

    private fun preview(
        name: String,
        state: SessionPreviewUiState,
    ) = captureAllVariants(name) {
        ThelpyTheme { SessionPreviewScreen(state = state, onBack = {}, onOpenHelp = {}, onOpenProfile = {}) }
    }
}
