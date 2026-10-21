package pl.thelpy.feature.notes

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabIndicatorScope
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.NoteItem
import pl.thelpy.core.designsystem.component.NoteSection
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.NoteItemKind
import java.time.LocalDate

/**
 * P24 destination: wires [NotesViewModel] to [NotesScreen]. [requestedTab] comes from `showNotesTab` (another screen
 * asked for a sub-tab); it is applied once and then cleared with [onConsumeRequestedTab].
 */
@Composable
internal fun NotesRoute(
    requestedTab: NotesTab?,
    onConsumeRequestedTab: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenArchivedCycle: (String) -> Unit,
    onOpenSessionPreview: () -> Unit,
    momentsContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NotesViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val consumeRequestedTab by rememberUpdatedState(onConsumeRequestedTab)
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            viewModel.onEvent(NotesEvent.TabSelected(requestedTab))
            consumeRequestedTab()
        }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onEvent(NotesEvent.Opened)
        onStopOrDispose { viewModel.onEvent(NotesEvent.Hidden) }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            val message =
                when (effect) {
                    NotesEffect.Shared -> R.string.notes_shared
                    NotesEffect.ShareNotSessionDay -> R.string.notes_share_not_session_day
                    NotesEffect.ShareFailed -> R.string.notes_share_failed
                }
            snackbarHostState.currentSnackbarData?.dismiss()
            launch { snackbarHostState.showSnackbar(resources.getString(message)) }
        }
    }
    SecureScreenEffect()
    NotesScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        onOpenArchivedCycle = onOpenArchivedCycle,
        onOpenSessionPreview = onOpenSessionPreview,
        momentsContent = momentsContent,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
    val sheet = (state as? NotesUiState.Content)?.sessionSheet
    if (sheet != null) {
        SessionDaySheet(
            sheet = sheet,
            onChoose = { viewModel.onEvent(NotesEvent.SessionChoice(it)) },
            onDismiss = { viewModel.onEvent(NotesEvent.DismissSessionSheet) },
        )
    }
}

/**
 * P24 Notes (SPEC §5.2): large top bar, sub-tabs Notatka / Momenty / Archiwum (as enabled by the config), then the
 * selected sub-tab. Stateless; the Momenty sub-tab is [momentsContent] from `:feature:moments`.
 */
@Composable
internal fun NotesScreen(
    state: NotesUiState,
    onEvent: (NotesEvent) -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenArchivedCycle: (String) -> Unit,
    onOpenSessionPreview: () -> Unit,
    momentsContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        NotesContent(
            state = state,
            onEvent = onEvent,
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
            onOpenArchivedCycle = onOpenArchivedCycle,
            onOpenSessionPreview = onOpenSessionPreview,
            momentsContent = momentsContent,
        )
        ThelpySnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(ThelpyTheme.spacing.l),
        )
    }
}

@Composable
private fun NotesContent(
    state: NotesUiState,
    onEvent: (NotesEvent) -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenArchivedCycle: (String) -> Unit,
    onOpenSessionPreview: () -> Unit,
    momentsContent: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        ThelpyTopBar(
            title = stringResource(R.string.notes_title_notes),
            large = true,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
        when (state) {
            NotesUiState.Loading -> {
                Box(modifier = Modifier.weight(1f))
            }

            is NotesUiState.Content -> {
                if (state.tabs.size > 1) {
                    NotesTabs(
                        tabs = state.tabs,
                        selected = state.selectedTab,
                        onSelect = { onEvent(NotesEvent.TabSelected(it)) },
                    )
                }
                when (state.selectedTab) {
                    NotesTab.NOTE -> {
                        NoteTabContent(
                            state = state,
                            onEvent = onEvent,
                            onOpenSessionPreview = onOpenSessionPreview,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    NotesTab.MOMENTS -> {
                        momentsContent(Modifier.weight(1f))
                    }

                    NotesTab.ARCHIVE -> {
                        ArchiveTabContent(
                            archive = state.archive,
                            onOpen = onOpenArchivedCycle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesTabs(
    tabs: List<NotesTab>,
    selected: NotesTab,
    onSelect: (NotesTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val selectedIndex = tabs.indexOf(selected).coerceAtLeast(0)
    val label = stringResource(R.string.notes_tabs_label)
    val rowModifier = modifier.semantics { contentDescription = label }
    val indicator: @Composable TabIndicatorScope.() -> Unit = {
        TabRowDefaults.SecondaryIndicator(
            modifier = Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
            color = colors.primary,
        )
    }
    val tabItems: @Composable () -> Unit = {
        tabs.forEach { tab ->
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                selectedContentColor = colors.primary,
                unselectedContentColor = colors.textSecondary,
                text = {
                    Text(text = stringResource(tab.labelRes()), style = ThelpyTheme.typography.label, maxLines = 1)
                },
            )
        }
    }
    // Equal-width tabs would break "Momenty" / "Archiwum" mid-word with large text: scroll instead (T-081).
    if (LocalDensity.current.fontScale >= SCROLLABLE_TABS_FONT_SCALE) {
        SecondaryScrollableTabRow(
            selectedTabIndex = selectedIndex,
            modifier = rowModifier,
            containerColor = colors.background,
            contentColor = colors.textPrimary,
            edgePadding = ThelpyTheme.spacing.screenHorizontal,
            indicator = indicator,
            divider = {},
            tabs = tabItems,
        )
    } else {
        SecondaryTabRow(
            selectedTabIndex = selectedIndex,
            modifier = rowModifier,
            containerColor = colors.background,
            contentColor = colors.textPrimary,
            indicator = indicator,
            divider = {},
            tabs = tabItems,
        )
    }
}

/** Font scale from which the sub-tabs scroll instead of sharing the width equally. */
private const val SCROLLABLE_TABS_FONT_SCALE = 1.5f

private fun NotesTab.labelRes(): Int =
    when (this) {
        NotesTab.NOTE -> R.string.notes_tab_note
        NotesTab.MOMENTS -> R.string.notes_tab_moments
        NotesTab.ARCHIVE -> R.string.notes_tab_archive
    }

@Composable
private fun NoteTabContent(
    state: NotesUiState.Content,
    onEvent: (NotesEvent) -> Unit,
    onOpenSessionPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TabColumn(modifier = modifier.imePadding()) {
        state.sessionDay?.let { day ->
            SessionDayCard(day = day, onOpenSheet = { onEvent(NotesEvent.OpenSessionSheet) })
        }
        ThelpyBanner(
            text =
                stringResource(
                    if (state.readOnly) R.string.notes_read_only_banner else R.string.notes_private_banner,
                ),
            tone = if (state.readOnly) BannerTone.Neutral else BannerTone.Privacy,
        )
        state.sections.forEach { section ->
            val title = section.title ?: stringResource(defaultSectionTitle(section.key))
            val items = section.items.map { noteItem(it, state.today) }
            if (state.readOnly) {
                ReadOnlySection(title = title, text = section.text, items = items)
            } else {
                NoteSection(
                    title = title,
                    text = section.text,
                    onTextChange = { onEvent(NotesEvent.SectionChanged(section.key, title, it)) },
                    items = items,
                    custom = section.custom,
                )
            }
        }
        ThelpyButton(
            text = stringResource(R.string.notes_action_session_preview),
            onClick = onOpenSessionPreview,
            variant = ThelpyButtonVariant.Text,
            fullWidth = true,
        )
    }
}

@Composable
internal fun TabColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
        content = content,
    )
}

internal fun defaultSectionTitle(key: String): Int =
    when (key) {
        "week" -> R.string.notes_section_week
        "feelings" -> R.string.notes_section_feelings
        else -> R.string.notes_section_talk
    }

@Composable
internal fun noteItem(
    item: NoteItemUi,
    today: LocalDate,
): NoteItem {
    val date = item.momentDate
    val time = item.momentTime
    val text =
        if (item.kind == NoteItemKind.MOMENT && date != null && time != null) {
            val whenLabel = stringResource(R.string.notes_day_time, formatDayMonth(date, today), formatTime(time))
            val description = item.momentDescription
            if (description.isNullOrBlank()) {
                stringResource(R.string.notes_item_moment, whenLabel)
            } else {
                stringResource(R.string.notes_item_moment_described, whenLabel, description)
            }
        } else {
            item.label
        }
    return NoteItem(
        id = item.id,
        text = text,
        icon = if (item.kind == NoteItemKind.MOMENT) ThelpyIcons.Moment else null,
    )
}

/** A section of an ended therapy (P32) or an archived cycle (P26): title and text, no field. */
@Composable
internal fun ReadOnlySection(
    title: String,
    text: String,
    items: List<NoteItem>,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        items.forEach { item ->
            Text(text = item.text, style = ThelpyTheme.typography.body, color = colors.textPrimary)
        }
        Text(
            text = text.ifBlank { stringResource(R.string.notes_section_empty_read_only) },
            style = ThelpyTheme.typography.body,
            color = if (text.isBlank()) colors.textSecondary else colors.textPrimary,
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun NotesScreenPreview() {
    ThelpyTheme {
        NotesScreen(
            state = NotesPreviewData.withItems,
            onEvent = {},
            onOpenHelp = {},
            onOpenProfile = {},
            onOpenArchivedCycle = {},
            onOpenSessionPreview = {},
            momentsContent = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun NotesScreenEmptyPreview() {
    ThelpyTheme {
        NotesScreen(
            state = NotesPreviewData.empty,
            onEvent = {},
            onOpenHelp = {},
            onOpenProfile = {},
            onOpenArchivedCycle = {},
            onOpenSessionPreview = {},
            momentsContent = {},
        )
    }
}
