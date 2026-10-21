package pl.thelpy.feature.tasks.task

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.NoteSection
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.tasks.R
import pl.thelpy.feature.tasks.common.formatDayMonth
import pl.thelpy.feature.tasks.common.recurrenceLabel
import pl.thelpy.feature.tasks.common.reminderLabel
import pl.thelpy.feature.tasks.common.shortDayName
import pl.thelpy.feature.tasks.common.weekdayName

/** P22 Zadanie; deep link `thelpy://task/{taskId}` (task reminder). */
@Composable
internal fun TaskRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TaskViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                TaskEffect.SaveFailed -> {
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.tasks_save_failed)) }
                }
            }
        }
    }
    TaskScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = { event ->
            when (event) {
                TaskEvent.Back -> onBack()
                TaskEvent.OpenHelp -> onOpenHelp()
                TaskEvent.OpenProfile -> onOpenProfile()
                is TaskEvent.NoteChanged, TaskEvent.MarkDone -> viewModel.onEvent(event)
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun TaskScreen(
    state: TaskUiState,
    onEvent: (TaskEvent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.tasks_title_task),
            onBack = { onEvent(TaskEvent.Back) },
            onHelp = { onEvent(TaskEvent.OpenHelp) },
            onProfile = { onEvent(TaskEvent.OpenProfile) },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state) {
                TaskUiState.Loading -> Unit
                TaskUiState.NotFound -> TaskNotFound()
                is TaskUiState.Content -> TaskContent(state, onEvent)
            }
            ThelpySnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(ThelpyTheme.spacing.s),
            )
        }
    }
}

@Composable
private fun TaskContent(
    content: TaskUiState.Content,
    onEvent: (TaskEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(
                    start = ThelpyTheme.spacing.screenHorizontal,
                    end = ThelpyTheme.spacing.screenHorizontal,
                    top = ThelpyTheme.spacing.s,
                    bottom = ThelpyTheme.spacing.section,
                ),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.l),
    ) {
        if (content.readOnly) {
            ThelpyBanner(text = stringResource(R.string.tasks_therapy_ended), tone = BannerTone.Neutral)
        }
        Text(
            text = content.title,
            style = ThelpyTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (content.description.isNotBlank()) {
            Text(text = content.description, style = ThelpyTheme.typography.body, color = colors.textPrimary)
        }
        Text(
            text =
                listOfNotNull(
                    recurrenceLabel(content.recurrence),
                    reminderLabel(content.reminderTime),
                ).joinToString(" · "),
            style = ThelpyTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        WeekDots(days = content.week)
        val done = content.done
        if (done != null) {
            DoneSummary(done)
        } else if (!content.readOnly) {
            NoteSection(
                title = stringResource(R.string.tasks_note_label),
                text = content.note,
                onTextChange = { onEvent(TaskEvent.NoteChanged(it)) },
                limit = TaskViewModel.NOTE_LIMIT,
            )
            Text(
                text = stringResource(R.string.tasks_note_hint),
                style = ThelpyTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            ThelpyButton(
                text = stringResource(R.string.tasks_done_action),
                onClick = { onEvent(TaskEvent.MarkDone) },
                enabled = content.canComplete,
                loading = content.saving,
                icon = ThelpyIcons.Check,
                fullWidth = true,
            )
        }
    }
}

@Composable
private fun DoneSummary(
    done: TaskDone,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                // Replaces the "Zrobione" button after marking the task done: read as one item and announced.
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .background(colors.primaryContainer, ThelpyTheme.shapes.medium)
                .padding(ThelpyTheme.spacing.cardPadding),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        ) {
            Icon(
                imageVector = ThelpyIcons.Check,
                contentDescription = null,
                tint = colors.onPrimaryContainer,
            )
            Text(
                text =
                    if (done.today) {
                        stringResource(R.string.tasks_done_today)
                    } else {
                        stringResource(R.string.tasks_done_on, formatDayMonth(done.date))
                    },
                style = ThelpyTheme.typography.titleSmall,
                color = colors.onPrimaryContainer,
            )
        }
        done.note?.let { note ->
            Text(text = note, style = ThelpyTheme.typography.body, color = colors.onPrimaryContainer)
        }
    }
}

/** "W tym tygodniu": seven labelled dots, filled = done, ring = planned, small dot = nothing planned. */
@Composable
private fun WeekDots(
    days: List<WeekDay>,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = stringResource(R.string.tasks_week_title),
            style = ThelpyTheme.typography.label,
            color = colors.textSecondary,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEach { day ->
                val description =
                    stringResource(
                        when (day.status) {
                            WeekDayStatus.Done -> R.string.tasks_week_day_done
                            WeekDayStatus.Planned -> R.string.tasks_week_day_planned
                            WeekDayStatus.Free -> R.string.tasks_week_day_free
                        },
                        weekdayName(day.date.dayOfWeek),
                    )
                Column(
                    modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
                ) {
                    Text(
                        text = stringResource(shortDayName(day.date.dayOfWeek)),
                        style =
                            ThelpyTheme.typography.caption.copy(
                                fontWeight = if (day.isToday) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        color = if (day.isToday) colors.textPrimary else colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                    DayDot(day.status)
                }
            }
        }
    }
}

@Composable
private fun DayDot(status: WeekDayStatus) {
    val colors = ThelpyTheme.colors
    Box(modifier = Modifier.size(DotBox), contentAlignment = Alignment.Center) {
        when (status) {
            WeekDayStatus.Done -> {
                Box(
                    modifier = Modifier.size(DotBox).background(colors.primary, ThelpyTheme.shapes.full),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ThelpyIcons.Check,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(CheckSize),
                    )
                }
            }

            WeekDayStatus.Planned -> {
                Box(modifier = Modifier.size(DotBox).border(RingWidth, colors.outlineStrong, ThelpyTheme.shapes.full))
            }

            WeekDayStatus.Free -> {
                Box(modifier = Modifier.size(FreeDot).background(colors.outline, ThelpyTheme.shapes.full))
            }
        }
    }
}

private val DotBox = 24.dp
private val CheckSize = 16.dp
private val FreeDot = 6.dp
private val RingWidth = 2.dp

@Composable
private fun TaskNotFound(modifier: Modifier = Modifier) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = ThelpyTheme.spacing.screenHorizontal, vertical = ThelpyTheme.spacing.xl),
    ) {
        EmptyState(
            title = stringResource(R.string.tasks_not_found_title),
            body = stringResource(R.string.tasks_not_found_body),
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun TaskScreenPreview() {
    ThelpyTheme { TaskScreen(state = TaskPreviewData.todo, onEvent = {}) }
}

@Preview(name = "done today")
@Composable
private fun TaskScreenDonePreview() {
    ThelpyTheme { TaskScreen(state = TaskPreviewData.doneToday, onEvent = {}) }
}
