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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.DayMood
import pl.thelpy.core.designsystem.component.MoodHistory
import pl.thelpy.core.designsystem.component.MoodHistoryMode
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
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBackToToday)
    SavedScreen(
        state = state,
        onBackToToday = onBackToToday,
        onOpenHistory = onOpenHistory,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
    )
}

/** P13 Zapisano: calm check, "Zapisano ocenę na dziś", the last 7 days, Tonal "Wróć do Dziś". No back arrow. */
@Composable
internal fun SavedScreen(
    state: RatingUiState,
    onBackToToday: () -> Unit,
    onOpenHistory: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    val colors = ThelpyTheme.colors
    RatingStepScaffold(
        title = stringResource(R.string.rating_title_feelings),
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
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
        if (state is RatingUiState.Content) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.m)) {
                Text(
                    text = stringResource(R.string.rating_week_title),
                    style = ThelpyTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
                MoodHistory(days = weekDays(state.week), mode = MoodHistoryMode.Week)
            }
        }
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
            onBackToToday = {},
            onOpenHistory = {},
            onHelp = {},
            onProfile = {},
        )
    }
}
