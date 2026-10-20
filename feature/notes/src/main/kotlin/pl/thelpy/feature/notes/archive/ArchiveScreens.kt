package pl.thelpy.feature.notes.archive

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.feature.notes.ArchiveTabContent
import pl.thelpy.feature.notes.R
import pl.thelpy.feature.notes.ReadOnlySection
import pl.thelpy.feature.notes.SecureScreenEffect
import pl.thelpy.feature.notes.TabColumn
import pl.thelpy.feature.notes.defaultSectionTitle
import pl.thelpy.feature.notes.formatDate
import pl.thelpy.feature.notes.noteItem

/** P26 Archiwum list destination. */
@Composable
internal fun ArchiveRoute(
    onBack: () -> Unit,
    onOpenCycle: (String) -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArchiveViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SecureScreenEffect()
    ArchiveScreen(
        state = state,
        onBack = onBack,
        onOpenCycle = onOpenCycle,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
    )
}

/** P26 Archiwum: past cycles by session date (SPEC §5.2: list, empty). Stateless. */
@Composable
internal fun ArchiveScreen(
    state: ArchiveUiState,
    onBack: () -> Unit,
    onOpenCycle: (String) -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.notes_title_archive),
            onBack = onBack,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
        when (state) {
            ArchiveUiState.Loading -> {
                Box(modifier = Modifier.weight(1f))
            }

            is ArchiveUiState.Content -> {
                ArchiveTabContent(archive = state.cycles, onOpen = onOpenCycle, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** P26 detail destination. */
@Composable
internal fun ArchivedCycleRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArchivedCycleViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SecureScreenEffect()
    ArchivedCycleScreen(
        state = state,
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
    )
}

/** P26 detail: the note of a past cycle, read-only, with what happened to it on session day. Stateless. */
@Composable
internal fun ArchivedCycleScreen(
    state: ArchivedCycleUiState,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title =
        when (state) {
            is ArchivedCycleUiState.Content -> {
                stringResource(
                    R.string.notes_archive_cycle,
                    formatDate(state.sessionDate),
                )
            }

            else -> {
                stringResource(R.string.notes_title_archive)
            }
        }
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(title = title, onBack = onBack, onHelp = onOpenHelp, onProfile = onOpenProfile)
        when (state) {
            ArchivedCycleUiState.Loading -> {
                Box(modifier = Modifier.weight(1f))
            }

            ArchivedCycleUiState.NotFound -> {
                TabColumn(modifier = Modifier.weight(1f)) {
                    EmptyState(
                        title = stringResource(R.string.notes_archived_not_found_title),
                        body = stringResource(R.string.notes_archived_not_found_body),
                    )
                }
            }

            is ArchivedCycleUiState.Content -> {
                ArchivedCycleContent(state = state, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ArchivedCycleContent(
    state: ArchivedCycleUiState.Content,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    TabColumn(modifier = modifier) {
        ThelpyBanner(text = stringResource(R.string.notes_archived_read_only), tone = BannerTone.Neutral)
        Text(
            text =
                stringResource(
                    if (state.shareMode == NoteShareMode.SHARED) {
                        R.string.notes_archived_status_shared
                    } else {
                        R.string.notes_archived_status_not_sent
                    },
                ),
            style = ThelpyTheme.typography.body,
            color = colors.textSecondary,
        )
        if (state.sections.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.notes_archived_empty_title),
                body = stringResource(R.string.notes_archived_empty_body),
            )
        }
        state.sections.forEach { section ->
            ReadOnlySection(
                title = section.title ?: stringResource(defaultSectionTitle(section.key)),
                text = section.text,
                items = section.items.map { noteItem(it, state.today) },
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ArchivedCyclePreview() {
    ThelpyTheme {
        ArchivedCycleScreen(state = ArchivePreviewData.cycle, onBack = {}, onOpenHelp = {}, onOpenProfile = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ArchivePreview() {
    ThelpyTheme {
        ArchiveScreen(
            state = ArchivePreviewData.list,
            onBack = {},
            onOpenCycle = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}
