package pl.thelpy.feature.tasks.therapy

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.SessionCard
import pl.thelpy.core.designsystem.component.SessionViewStatus
import pl.thelpy.core.designsystem.component.TaskItem
import pl.thelpy.core.designsystem.component.TaskItemState
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.tasks.R
import pl.thelpy.feature.tasks.common.TaskProgress
import pl.thelpy.feature.tasks.common.formatTime
import pl.thelpy.feature.tasks.common.formatWeekdayDate
import pl.thelpy.feature.tasks.common.polishPluralStringResource
import pl.thelpy.feature.tasks.common.recurrenceLabel
import pl.thelpy.feature.tasks.common.reminderLabel

/** P21 Terapia (tab root). Opening a task, P27 and the top bar actions leave through callbacks. */
@Composable
internal fun TherapyRoute(
    onOpenTask: (taskId: String) -> Unit,
    onOpenSessionPreview: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TherapyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                TherapyEffect.SaveFailed -> {
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.tasks_save_failed)) }
                }
            }
        }
    }
    TherapyScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = { event ->
            when (event) {
                is TherapyEvent.OpenTask -> onOpenTask(event.taskId)
                TherapyEvent.OpenSessionPreview -> onOpenSessionPreview()
                TherapyEvent.OpenHelp -> onOpenHelp()
                TherapyEvent.OpenProfile -> onOpenProfile()
                is TherapyEvent.ToggleTask -> viewModel.onEvent(event)
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun TherapyScreen(
    state: TherapyUiState,
    onEvent: (TherapyEvent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.tasks_title_therapy),
            large = true,
            onHelp = { onEvent(TherapyEvent.OpenHelp) },
            onProfile = { onEvent(TherapyEvent.OpenProfile) },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state) {
                TherapyUiState.Loading -> {
                    Unit
                }

                is TherapyUiState.Content -> {
                    TherapyBody(
                        state.session,
                        state.readOnly,
                        onEvent,
                    ) { TaskList(state, onEvent) }
                }

                is TherapyUiState.Empty -> {
                    TherapyBody(state.session, state.readOnly, onEvent) { NoTasks() }
                }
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
private fun TherapyBody(
    session: TherapySession?,
    readOnly: Boolean,
    onEvent: (TherapyEvent) -> Unit,
    modifier: Modifier = Modifier,
    tasks: @Composable () -> Unit,
) {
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
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap),
    ) {
        if (readOnly) {
            ThelpyBanner(text = stringResource(R.string.tasks_therapy_ended), tone = BannerTone.Neutral)
        }
        session?.let { TherapySessionCard(it) }
        Text(
            text = stringResource(R.string.tasks_section_homework),
            style = ThelpyTheme.typography.title,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() }.padding(top = ThelpyTheme.spacing.m),
        )
        tasks()
        ThelpyButton(
            text = stringResource(R.string.tasks_action_session_preview),
            onClick = { onEvent(TherapyEvent.OpenSessionPreview) },
            variant = ThelpyButtonVariant.Text,
            fullWidth = true,
        )
    }
}

@Composable
private fun TaskList(
    content: TherapyUiState.Content,
    onEvent: (TherapyEvent) -> Unit,
) {
    val summary =
        when {
            content.allDoneToday -> stringResource(R.string.tasks_all_done_today)
            content.dueToday > 0 -> stringResource(R.string.tasks_progress_today, content.doneToday, content.dueToday)
            else -> null
        }
    summary?.let {
        // Changes when a task is checked off in the list below: TalkBack announces the new count.
        Text(
            text = it,
            style = ThelpyTheme.typography.bodySmall,
            color = ThelpyTheme.colors.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
    content.tasks.forEach { task ->
        TaskItem(
            title = task.title,
            recurrenceLabel = recurrenceLabel(task.recurrence),
            reminderLabel = reminderLabel(task.reminderTime),
            state =
                when (task.progress) {
                    TaskProgress.Todo -> TaskItemState.Todo
                    TaskProgress.Done -> TaskItemState.Done
                    TaskProgress.Waiting -> TaskItemState.Waiting
                },
            onToggle = { if (!content.readOnly) onEvent(TherapyEvent.ToggleTask(task.id)) },
            onOpen = { onEvent(TherapyEvent.OpenTask(task.id)) },
            toggleEnabled = !content.readOnly,
        )
    }
}

@Composable
private fun NoTasks(modifier: Modifier = Modifier) {
    EmptyState(
        title = stringResource(R.string.tasks_empty_title),
        body = stringResource(R.string.tasks_empty_body),
        modifier = modifier,
    )
}

@Composable
private fun TherapySessionCard(
    session: TherapySession,
    modifier: Modifier = Modifier,
) {
    val relative =
        when (session.daysUntil) {
            0L -> {
                stringResource(R.string.tasks_session_today)
            }

            1L -> {
                stringResource(R.string.tasks_session_tomorrow)
            }

            else -> {
                polishPluralStringResource(
                    R.plurals.tasks_session_in_days,
                    session.daysUntil.toInt(),
                    session.daysUntil,
                )
            }
        }
    SessionCard(
        dateLabel = formatWeekdayDate(session.date),
        timeLabel = formatTime(session.time),
        relativeLabel = relative,
        viewStatus = if (session.viewToday) SessionViewStatus.Today else SessionViewStatus.Locked,
        therapistName = session.therapistName,
        modifier = modifier,
    )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun TherapyScreenPreview() {
    ThelpyTheme { TherapyScreen(state = TherapyPreviewData.inProgress, onEvent = {}) }
}

@Preview(name = "empty")
@Composable
private fun TherapyScreenEmptyPreview() {
    ThelpyTheme { TherapyScreen(state = TherapyPreviewData.empty, onEvent = {}) }
}
