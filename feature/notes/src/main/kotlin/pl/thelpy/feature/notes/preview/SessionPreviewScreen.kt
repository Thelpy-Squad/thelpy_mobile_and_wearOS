package pl.thelpy.feature.notes.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.notes.R
import pl.thelpy.feature.notes.SecureScreenEffect
import pl.thelpy.feature.notes.TabColumn
import pl.thelpy.feature.notes.formatDayMonth
import pl.thelpy.feature.notes.formatTime
import java.time.DayOfWeek
import java.time.LocalDate

/** P27 destination: wires [SessionPreviewViewModel] to [SessionPreviewScreen]. */
@Composable
internal fun SessionPreviewRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SessionPreviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SecureScreenEffect()
    SessionPreviewScreen(
        state = state,
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
    )
}

/**
 * P27 Co zobaczy terapeuta (SPEC §5.2): when the therapist sees it, then the moment counts by day and part of day (no
 * content), the task completions and the note only if it was shared. Stateless.
 */
@Composable
internal fun SessionPreviewScreen(
    state: SessionPreviewUiState,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.notes_title_session_preview),
            onBack = onBack,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
        when (state) {
            SessionPreviewUiState.Loading -> Box(modifier = Modifier.weight(1f))
            is SessionPreviewUiState.Content -> PreviewContent(state = state, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun PreviewContent(
    state: SessionPreviewUiState.Content,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    TabColumn(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        ) {
            Icon(imageVector = ThelpyIcons.Session, contentDescription = null, tint = colors.primary)
            Text(
                text = scheduleText(state.schedule, state.today),
                style = ThelpyTheme.typography.titleSmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        ThelpyBanner(text = stringResource(R.string.notes_preview_privacy), tone = BannerTone.Privacy)
        Text(
            text =
                stringResource(
                    R.string.notes_preview_period,
                    formatDayMonth(state.from, state.today),
                    formatDayMonth(state.to, state.today),
                ),
            style = ThelpyTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        state.moments?.let { MomentsCard(moments = it, today = state.today) }
        state.tasks?.let { TasksCard(tasks = it, today = state.today) }
        state.note?.let { NoteCard(note = it) }
    }
}

@Composable
private fun scheduleText(
    schedule: PreviewSchedule,
    today: LocalDate,
): String =
    when (schedule) {
        PreviewSchedule.None -> {
            stringResource(R.string.notes_preview_when_none)
        }

        PreviewSchedule.Ended -> {
            stringResource(R.string.notes_preview_when_ended)
        }

        is PreviewSchedule.Today -> {
            stringResource(R.string.notes_preview_when_today, formatTime(schedule.time))
        }

        is PreviewSchedule.Upcoming -> {
            stringResource(
                R.string.notes_preview_when_upcoming,
                stringResource(schedule.date.dayOfWeek.onDayRes()),
                formatDayMonth(schedule.date, today),
                formatTime(schedule.time),
            )
        }
    }

private fun DayOfWeek.onDayRes(): Int =
    when (this) {
        DayOfWeek.MONDAY -> R.string.notes_preview_on_monday
        DayOfWeek.TUESDAY -> R.string.notes_preview_on_tuesday
        DayOfWeek.WEDNESDAY -> R.string.notes_preview_on_wednesday
        DayOfWeek.THURSDAY -> R.string.notes_preview_on_thursday
        DayOfWeek.FRIDAY -> R.string.notes_preview_on_friday
        DayOfWeek.SATURDAY -> R.string.notes_preview_on_saturday
        DayOfWeek.SUNDAY -> R.string.notes_preview_on_sunday
    }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SessionPreviewBeforePreview() {
    ThelpyTheme {
        SessionPreviewScreen(
            state = SessionPreviewPreviewData.beforeSessionDay,
            onBack = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SessionPreviewSessionDayPreview() {
    ThelpyTheme {
        SessionPreviewScreen(
            state = SessionPreviewPreviewData.sessionDay,
            onBack = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}
