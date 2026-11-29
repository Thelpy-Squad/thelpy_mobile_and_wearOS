package pl.thelpy.feature.moments.describe

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmotionGroup
import pl.thelpy.core.designsystem.component.EmotionGroupLayout
import pl.thelpy.core.designsystem.component.EmotionSection
import pl.thelpy.core.designsystem.component.EmotionTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.NoteSection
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
import pl.thelpy.feature.moments.common.ArousalValenceSliders
import pl.thelpy.feature.moments.common.MomentTension
import pl.thelpy.feature.moments.common.MomentTensionChart
import pl.thelpy.feature.moments.common.TensionSeries
import pl.thelpy.feature.moments.common.dayTimeLabel
import pl.thelpy.feature.moments.common.feelingLabel
import pl.thelpy.feature.moments.common.feelingLabels
import pl.thelpy.feature.moments.common.formatTime
import pl.thelpy.feature.moments.describe.DescribeMomentUiState.Content
import java.time.LocalDate
import java.time.LocalTime

/** P16 destination: wires [DescribeMomentViewModel] to [DescribeMomentScreen]; [onClose] leaves the screen. */
@Composable
internal fun DescribeMomentRoute(
    onClose: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DescribeMomentViewModel = hiltViewModel(),
) {
    SecureScreen() // P16 is private: FLAG_SECURE (SPEC §12, T-072).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val saveFailed = stringResource(R.string.moments_describe_save_failed)
    val added = stringResource(R.string.moments_session_added)
    val removed = stringResource(R.string.moments_session_removed)
    val undo = stringResource(R.string.moments_session_undo)
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            // A new message replaces the shown one; showing never blocks the next effect (e.g. Close).
            snackbarHostState.currentSnackbarData?.dismiss()
            when (effect) {
                DescribeMomentEffect.Close -> {
                    close()
                }

                DescribeMomentEffect.SaveFailed -> {
                    launch { snackbarHostState.showSnackbar(saveFailed) }
                }

                is DescribeMomentEffect.TakeToSessionToggled -> {
                    launch {
                        val result =
                            snackbarHostState.showSnackbar(
                                message = if (effect.added) added else removed,
                                actionLabel = undo,
                                duration = SnackbarDuration.Short,
                            )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onEvent(DescribeMomentEvent.UndoTakeToSession)
                        }
                    }
                }
            }
        }
    }
    DescribeMomentScreen(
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
 * P16 Opis momentu (SPEC §5.2): time and source, the tension around the moment, "Co się działo?", feelings,
 * "Weź na sesję", "Zapisz" and "Opiszę później". Stateless.
 */
@Composable
internal fun DescribeMomentScreen(
    state: DescribeMomentUiState,
    onEvent: (DescribeMomentEvent) -> Unit,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Box(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            ThelpyTopBar(
                title = stringResource(R.string.moments_title_describe),
                onBack = onBack,
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
            )
            when (state) {
                DescribeMomentUiState.Loading -> {
                    Box(modifier = Modifier.weight(1f))
                }

                DescribeMomentUiState.NotFound -> {
                    EmptyState(
                        title = stringResource(R.string.moments_not_found_title),
                        body = stringResource(R.string.moments_not_found_body),
                        actionLabel = stringResource(R.string.moments_back),
                        onAction = onBack,
                    )
                }

                is Content -> {
                    if (state.readOnly) {
                        ReadOnlyMomentContent(state = state, onEvent = onEvent, modifier = Modifier.weight(1f))
                    } else {
                        DescribeMomentContent(
                            state = state,
                            onEvent = onEvent,
                            modifier = Modifier.weight(1f),
                        )
                    }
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
private fun DescribeMomentContent(
    state: Content,
    onEvent: (DescribeMomentEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
    ) {
        MomentHeader(state = state)
        if (state.tension != null) {
            MomentTensionChart(tension = state.tension, timeLabel = formatTime(state.time))
        } else {
            Text(
                text = stringResource(R.string.moments_describe_no_data),
                style = ThelpyTheme.typography.bodySmall,
                color = ThelpyTheme.colors.textSecondary,
            )
        }
        if (state.showSliders) {
            ArousalSection(state = state, enabled = true, onEvent = onEvent)
        }
        NoteSection(
            title = stringResource(R.string.moments_describe_what_happened),
            text = state.description,
            onTextChange = { onEvent(DescribeMomentEvent.DescriptionChanged(it)) },
            limit = DescribeMomentViewModel.DESCRIPTION_LIMIT,
        )
        FeelingsPicker(
            selected = state.feelings,
            onToggle = { onEvent(DescribeMomentEvent.FeelingToggled(it)) },
        )
        TakeToSessionButton(
            added = state.takeToSession,
            onToggle = { onEvent(DescribeMomentEvent.TakeToSessionChanged(it)) },
        )
        // What the note item says (and, if the patient shares the note, the therapist reads): no time, no description.
        val sessionItemLabel =
            stringResource(
                if (state.source == MomentSource.WATCH) {
                    R.string.moments_session_item_watch
                } else {
                    R.string.moments_session_item_manual
                },
            )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            ThelpyButton(
                text = stringResource(R.string.moments_describe_save),
                onClick = { onEvent(DescribeMomentEvent.Save(sessionItemLabel)) },
                enabled = state.canSave,
                loading = state.saving,
                fullWidth = true,
            )
            ThelpyButton(
                text = stringResource(R.string.moments_describe_later),
                onClick = { onEvent(DescribeMomentEvent.Later) },
                variant = ThelpyButtonVariant.Text,
                enabled = !state.saving,
                fullWidth = true,
            )
        }
    }
}

/** P32: after the therapy ended the moment is shown as it was saved, without editing. */
@Composable
private fun ReadOnlyMomentContent(
    state: Content,
    onEvent: (DescribeMomentEvent) -> Unit,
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
        ThelpyBanner(text = stringResource(R.string.moments_therapy_ended), tone = BannerTone.Neutral)
        MomentHeader(state = state)
        if (state.tension != null) {
            MomentTensionChart(tension = state.tension, timeLabel = formatTime(state.time))
        }
        if (state.showSliders) {
            ArousalSection(state = state, enabled = false, onEvent = onEvent)
        }
        ReadOnlySection(
            title = stringResource(R.string.moments_describe_what_happened),
            text = state.description.ifBlank { stringResource(R.string.moments_detail_no_description) },
        )
        val labels = feelingLabels(state.feelings)
        ReadOnlySection(
            title = stringResource(R.string.moments_describe_feelings),
            text =
                if (labels.isEmpty()) {
                    stringResource(R.string.moments_detail_no_feelings)
                } else {
                    labels.joinToString(separator = " · ")
                },
        )
        ThelpyButton(
            text = stringResource(R.string.moments_back),
            onClick = { onEvent(DescribeMomentEvent.Later) },
            variant = ThelpyButtonVariant.Tonal,
            fullWidth = true,
        )
    }
}

/** Arousal field test (P16): "Jak się teraz czujesz?" with the two sliders; disabled once the therapy ended. */
@Composable
private fun ArousalSection(
    state: Content,
    enabled: Boolean,
    onEvent: (DescribeMomentEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = stringResource(R.string.arousal_section_title),
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        ArousalValenceSliders(
            arousal = state.arousal,
            valence = state.valence,
            onArousal = { onEvent(DescribeMomentEvent.ArousalChanged(it)) },
            onValence = { onEvent(DescribeMomentEvent.ValenceChanged(it)) },
            enabled = enabled,
        )
    }
}

@Composable
private fun ReadOnlySection(
    title: String,
    text: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(text = text, style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textPrimary)
    }
}

@Composable
private fun MomentHeader(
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

/** EmotionGroup works on labels; this maps them to and from the stored keys (D-015). */
@Composable
private fun FeelingsPicker(
    selected: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyByLabel = Feelings.all.mapNotNull { key -> feelingLabel(key)?.let { it to key } }.toMap()
    val labelByKey = keyByLabel.entries.associate { (label, key) -> key to label }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = stringResource(R.string.moments_describe_feelings),
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        EmotionGroup(
            sections =
                listOf(
                    EmotionSection(
                        EmotionTone.Pleasant,
                        Feelings.pleasant.chunked(ROW).map { it.mapNotNull(labelByKey::get) },
                    ),
                    EmotionSection(
                        EmotionTone.Difficult,
                        Feelings.difficult.chunked(ROW).map { it.mapNotNull(labelByKey::get) },
                    ),
                ),
            selected = selected.mapNotNull { labelByKey[it] }.toSet(),
            onToggle = { label -> keyByLabel[label]?.let(onToggle) },
            layout = EmotionGroupLayout.Wrap,
        )
    }
}

private val SourceIconSize = 16.dp

/** Chips per row of a feelings section (SPEC §9.3). */
private const val ROW = 5

internal object DescribeMomentPreviewData {
    val today: LocalDate = LocalDate.of(2026, 3, 2)

    /** Rises before the moment, settles after it (30 minutes, one value per minute). */
    val tension: MomentTension =
        MomentTension(
            values =
                List(TensionSeries.BUCKETS) { index ->
                    val distance = kotlin.math.abs(index - TensionSeries.MARKER_INDEX)
                    (0.85f - distance * 0.05f).coerceIn(0.15f, 1f)
                },
            muted = List(TensionSeries.BUCKETS) { false },
        )

    val empty: Content =
        Content(
            date = today,
            time = LocalTime.of(14, 32),
            today = today,
            source = MomentSource.WATCH,
            tension = tension,
            description = "",
            feelings = emptySet(),
            takeToSession = false,
        )

    val filled: Content =
        empty.copy(
            description = "Rozmowa o terminie w pracy. Trudno było powiedzieć, że nie zdążę.",
            feelings = setOf(Feelings.UNEASE, Feelings.FRUSTRATION, Feelings.TIREDNESS),
            takeToSession = true,
        )

    /** P32: the therapy ended, the moment is read-only. */
    val readOnly: Content = filled.copy(readOnly = true)

    /** Arousal field test: the sliders are shown, nothing chosen yet. */
    val withSliders: Content = empty.copy(showSliders = true)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DescribeMomentEmptyPreview() {
    ThelpyTheme {
        DescribeMomentScreen(
            state = DescribeMomentPreviewData.empty,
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
private fun DescribeMomentFilledPreview() {
    ThelpyTheme {
        DescribeMomentScreen(
            state = DescribeMomentPreviewData.filled,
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
private fun DescribeMomentReadOnlyPreview() {
    ThelpyTheme {
        DescribeMomentScreen(
            state = DescribeMomentPreviewData.readOnly,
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
private fun DescribeMomentWithSlidersPreview() {
    ThelpyTheme {
        DescribeMomentScreen(
            state = DescribeMomentPreviewData.withSliders,
            onEvent = {},
            onBack = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}
