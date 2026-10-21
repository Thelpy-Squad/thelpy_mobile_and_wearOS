package pl.thelpy.feature.rating

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.DayMood
import pl.thelpy.core.designsystem.component.MoodHistory
import pl.thelpy.core.designsystem.component.MoodHistoryMode
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.TakeToSessionButton
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.format.DateTimeFormatter
import java.util.Locale

/** P13 bound to the flow's [viewModel]. System back leaves the flow like "Wróć do Dziś" (the rating is stored). */
@Composable
internal fun SavedRoute(
    viewModel: RatingViewModel,
    onBackToToday: () -> Unit,
    onOpenHistory: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SecureScreen() // P13 is private: FLAG_SECURE (SPEC §12, T-072).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    BackHandler(onBack = onBackToToday)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effect.collect { effect ->
                if (effect is RatingEffect.FeelingsTakenToSession) {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val message = if (effect.added) R.string.rating_session_added else R.string.rating_session_removed
                    launch {
                        val result =
                            snackbarHostState.showSnackbar(
                                message = resources.getString(message),
                                actionLabel = resources.getString(R.string.rating_session_undo),
                                duration = SnackbarDuration.Short,
                            )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onEvent(RatingEvent.UndoTakeFeelingsToSession)
                        }
                    }
                }
            }
        }
    }
    SavedScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBackToToday = onBackToToday,
        onOpenHistory = onOpenHistory,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/** P13 Zapisano: calm check, "Zapisano ocenę na dziś", the last 7 days, Tonal "Wróć do Dziś". No back arrow. */
@Composable
internal fun SavedScreen(
    state: RatingUiState,
    onEvent: (RatingEvent) -> Unit,
    onBackToToday: () -> Unit,
    onOpenHistory: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    val spacing = ThelpyTheme.spacing
    val colors = ThelpyTheme.colors
    RatingStepScaffold(
        title = stringResource(R.string.rating_title_feelings),
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        bottom = {
            ThelpyButton(
                text = stringResource(R.string.rating_action_back_to_today),
                onClick = onBackToToday,
                variant = ThelpyButtonVariant.Tonal,
                fullWidth = true,
            )
            ThelpyButton(
                text = stringResource(R.string.rating_action_history),
                onClick = onOpenHistory,
                variant = ThelpyButtonVariant.Text,
                fullWidth = true,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.l),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(spacing.xxxl + spacing.xl)
                        .background(colors.primaryContainer, ThelpyTheme.shapes.full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ThelpyIcons.Check,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(spacing.xxl),
                )
            }
            Text(
                text = stringResource(R.string.rating_saved),
                style = ThelpyTheme.typography.headline,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (state is RatingUiState.Content && state.canTakeFeelingsToSession) {
            TakeFeelingsToSession(state = state, onEvent = onEvent)
        }
        if (state is RatingUiState.Content) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
                Text(
                    text = stringResource(R.string.rating_week_title),
                    style = ThelpyTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                MoodHistory(days = weekDays(state.week), mode = MoodHistoryMode.Week)
            }
        }
    }
}

/** "Weź na sesję" for the day's feelings: their names become items of the private note (T-051). */
@Composable
private fun TakeFeelingsToSession(
    state: RatingUiState.Content,
    onEvent: (RatingEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labels = state.visibleSelection.associateWith { feelingLabel(it) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = stringResource(R.string.rating_session_prompt),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
        )
        Text(
            text = labels.values.joinToString(", "),
            style = ThelpyTheme.typography.bodySmall,
            color = ThelpyTheme.colors.textSecondary,
        )
        TakeToSessionButton(
            added = state.feelingsTakenToSession,
            onToggle = { added -> onEvent(RatingEvent.TakeFeelingsToSession(added, labels)) },
        )
    }
}

@Composable
private fun weekDays(week: List<RatingDay>): List<DayMood> {
    val formatter = remember { DateTimeFormatter.ofPattern("EEEE d MMMM", PolishLocale) }
    return week.map { day ->
        DayMood(
            label = stringResource(dayShortLabelRes(day.date.dayOfWeek)),
            face = day.face,
            accessibilityLabel = day.date.format(formatter),
        )
    }
}

private val PolishLocale: Locale = Locale.forLanguageTag("pl-PL")

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SavedScreenPreview() {
    ThelpyTheme {
        SavedScreen(
            state = RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings, face = 4, todayFace = 4),
            onEvent = {},
            onBackToToday = {},
            onOpenHistory = {},
            onHelp = {},
            onProfile = {},
        )
    }
}
