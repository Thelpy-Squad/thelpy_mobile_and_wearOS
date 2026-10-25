package pl.thelpy.feature.moments.detail

import android.content.res.Configuration
import androidx.compose.foundation.background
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.TakeToSessionButton
import pl.thelpy.core.designsystem.component.TensionChart
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.feature.moments.R
import pl.thelpy.feature.moments.common.MomentTension
import pl.thelpy.feature.moments.common.MomentTensionChart
import pl.thelpy.feature.moments.common.TensionSeries
import pl.thelpy.feature.moments.common.dayTimeLabel
import pl.thelpy.feature.moments.common.feelingLabels
import pl.thelpy.feature.moments.common.formatTime
import pl.thelpy.feature.moments.detail.MomentDetailUiState.Content
import java.time.LocalDate
import java.time.LocalTime

/** P18 destination: [onEdit] opens P16 for the moment, [onClose] leaves (back, or after "Usuń"). */
@Composable
internal fun MomentDetailRoute(
    onEdit: (String) -> Unit,
    onClose: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MomentDetailViewModel = hiltViewModel(),
) {
    SecureScreen() // P18 is private: FLAG_SECURE (SPEC §12, T-072).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val failed = stringResource(R.string.moments_detail_action_failed)
    val edit by rememberUpdatedState(onEdit)
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is MomentDetailEffect.OpenEdit -> edit(effect.momentId)
                MomentDetailEffect.Deleted -> close()
                MomentDetailEffect.ActionFailed -> snackbarHostState.showSnackbar(failed)
            }
        }
    }
    MomentDetailScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onClose,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * P18 Szczegóły momentu (SPEC §5.2): time and source, the tension chart with its axis, description, feelings,
 * "Weź na sesję", "Edytuj" (or "Opisz" while the moment waits for a description) and "Usuń". Stateless.
 */
@Composable
internal fun MomentDetailScreen(
    state: MomentDetailUiState,
    onEvent: (MomentDetailEvent) -> Unit,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            ThelpyTopBar(
                title = stringResource(R.string.moments_title_detail),
                onBack = onBack,
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
            )
            when (state) {
                MomentDetailUiState.Loading -> {
                    Box(modifier = Modifier.weight(1f))
                }

                MomentDetailUiState.NotFound -> {
                    EmptyState(
                        title = stringResource(R.string.moments_not_found_title),
                        body = stringResource(R.string.moments_not_found_body),
                        actionLabel = stringResource(R.string.moments_back),
                        onAction = onBack,
                    )
                }

                is Content -> {
                    MomentDetailContent(state = state, onEvent = onEvent, modifier = Modifier.weight(1f))
                    if (state.confirmingDelete) DeleteDialog(onEvent = onEvent)
                }
            }
        }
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
private fun MomentDetailContent(
    state: Content,
    onEvent: (MomentDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
    ) {
        if (state.readOnly) {
            ThelpyBanner(text = stringResource(R.string.moments_therapy_ended), tone = BannerTone.Neutral)
        }
        DetailHeader(state = state)
        if (state.tension != null) {
            MomentTensionChart(tension = state.tension, timeLabel = formatTime(state.time))
        } else {
            SecondaryText(stringResource(R.string.moments_describe_no_data))
        }
        DetailSection(title = stringResource(R.string.moments_describe_what_happened)) {
            val description = state.description
            if (description.isNullOrBlank()) {
                SecondaryText(stringResource(R.string.moments_detail_no_description))
            } else {
                Text(text = description, style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textPrimary)
            }
        }
        DetailSection(title = stringResource(R.string.moments_describe_feelings)) {
            val labels = feelingLabels(state.feelings)
            if (labels.isEmpty()) {
                SecondaryText(stringResource(R.string.moments_detail_no_feelings))
            } else {
                Text(
                    text = labels.joinToString(separator = " · "),
                    style = ThelpyTheme.typography.body,
                    color = ThelpyTheme.colors.textPrimary,
                )
            }
        }
        if (!state.readOnly) DetailActions(state = state, onEvent = onEvent)
    }
}

/** "Weź na sesję", "Edytuj"/"Opisz" and "Usuń"; none of them after the therapy ended. */
@Composable
private fun DetailActions(
    state: Content,
    onEvent: (MomentDetailEvent) -> Unit,
) {
    val spacing = ThelpyTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.section)) {
        // What the note item says (and, if the patient shares the note, the therapist reads): no time, no description.
        val sessionItemLabel =
            stringResource(
                if (state.source == MomentSource.WATCH) {
                    R.string.moments_session_item_watch
                } else {
                    R.string.moments_session_item_manual
                },
            )
        TakeToSessionButton(
            added = state.takeToSession,
            onToggle = { onEvent(MomentDetailEvent.TakeToSessionChanged(it, sessionItemLabel)) },
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            ThelpyButton(
                text =
                    stringResource(
                        if (state.described) R.string.moments_detail_edit else R.string.moments_detail_describe,
                    ),
                onClick = { onEvent(MomentDetailEvent.Edit) },
                enabled = !state.busy,
                fullWidth = true,
            )
            // Not Destructive: that style is reserved for "Usuń wszystkie moje dane" (SPEC §4).
            ThelpyButton(
                text = stringResource(R.string.moments_detail_delete),
                onClick = { onEvent(MomentDetailEvent.DeleteRequested) },
                variant = ThelpyButtonVariant.Text,
                enabled = !state.busy,
                fullWidth = true,
            )
        }
    }
}

@Composable
private fun DetailHeader(
    state: Content,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
        Text(
            text = dayTimeLabel(state.date, state.time, state.today),
            style = ThelpyTheme.typography.title,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        ) {
            val watch = state.source == MomentSource.WATCH
            Icon(
                imageVector = if (watch) ThelpyIcons.Watch else ThelpyIcons.Manual,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(SourceIconSize),
            )
            Text(
                text = stringResource(if (watch) R.string.moments_source_watch else R.string.moments_source_manual),
                style = ThelpyTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun DetailSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun SecondaryText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = ThelpyTheme.typography.bodySmall,
        color = ThelpyTheme.colors.textSecondary,
        modifier = modifier,
    )
}

@Composable
private fun DeleteDialog(onEvent: (MomentDetailEvent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onEvent(MomentDetailEvent.DeleteDismissed) },
        title = { Text(text = stringResource(R.string.moments_detail_delete_title)) },
        text = { Text(text = stringResource(R.string.moments_detail_delete_body)) },
        confirmButton = {
            ThelpyButton(
                text = stringResource(R.string.moments_detail_delete_confirm),
                onClick = { onEvent(MomentDetailEvent.DeleteConfirmed) },
                variant = ThelpyButtonVariant.Text,
            )
        },
        dismissButton = {
            ThelpyButton(
                text = stringResource(R.string.moments_detail_delete_cancel),
                onClick = { onEvent(MomentDetailEvent.DeleteDismissed) },
                variant = ThelpyButtonVariant.Text,
            )
        },
        containerColor = ThelpyTheme.colors.surface,
    )
}

private val SourceIconSize = 16.dp

internal object MomentDetailPreviewData {
    val today: LocalDate = LocalDate.of(2026, 3, 2)

    /** Rises before the moment, settles after it (30 minutes, one value per minute). */
    private val tension: MomentTension =
        MomentTension(
            values =
                List(TensionSeries.BUCKETS) { index ->
                    val distance = kotlin.math.abs(index - TensionSeries.MARKER_INDEX)
                    (0.85f - distance * 0.05f).coerceIn(0.15f, 1f)
                },
            muted = List(TensionSeries.BUCKETS) { false },
        )

    /** Same moment, but the watch moved for the 8 minutes after it: those bars are greyed out (D-086). */
    val describedWithMovement: Content
        get() =
            described.copy(
                tension =
                    tension.copy(
                        muted =
                            List(TensionSeries.BUCKETS) { index ->
                                index in TensionSeries.MARKER_INDEX + 1..TensionSeries.MARKER_INDEX + 8
                            },
                    ),
            )

    val described: Content =
        Content(
            date = today,
            time = LocalTime.of(14, 32),
            today = today,
            source = MomentSource.WATCH,
            tension = tension,
            description = "Rozmowa o terminie w pracy. Trudno było powiedzieć, że nie zdążę.",
            feelings = setOf(Feelings.UNEASE, Feelings.FRUSTRATION, Feelings.TIREDNESS),
            takeToSession = true,
            described = true,
        )

    val notDescribed: Content =
        described.copy(
            date = today.minusDays(1),
            time = LocalTime.of(9, 5),
            source = MomentSource.MANUAL,
            tension = null,
            description = null,
            feelings = emptySet(),
            takeToSession = false,
            described = false,
        )

    /** P32: the therapy ended, the moment is read-only. */
    val readOnly: Content = described.copy(readOnly = true)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentDetailDescribedPreview() {
    ThelpyTheme {
        MomentDetailScreen(
            state = MomentDetailPreviewData.described,
            onEvent = {},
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
private fun MomentDetailNotDescribedPreview() {
    ThelpyTheme {
        MomentDetailScreen(
            state = MomentDetailPreviewData.notDescribed,
            onEvent = {},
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
private fun MomentDetailReadOnlyPreview() {
    ThelpyTheme {
        MomentDetailScreen(
            state = MomentDetailPreviewData.readOnly,
            onEvent = {},
            onBack = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}
