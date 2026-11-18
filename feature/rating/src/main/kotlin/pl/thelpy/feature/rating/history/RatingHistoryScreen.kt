package pl.thelpy.feature.rating.history

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.DayMood
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.MoodHistory
import pl.thelpy.core.designsystem.component.MoodHistoryMode
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.rating.R
import pl.thelpy.feature.rating.RatingDay
import pl.thelpy.feature.rating.dayShortLabelRes
import pl.thelpy.feature.rating.feelingLabel
import pl.thelpy.feature.rating.polishPluralStringResource
import java.time.format.DateTimeFormatter
import java.util.Locale

/** P14 bound to its ViewModel. */
@Composable
internal fun HistoryRoute(
    onBack: () -> Unit,
    onOpenCalendar: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RatingHistoryViewModel = hiltViewModel(),
) {
    SecureScreen() // P14 is private: FLAG_SECURE (SPEC §12, T-072).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RatingHistoryScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onOpenCalendar = onOpenCalendar,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
    )
}

/**
 * P14 Historia samopoczucia: segmented 7 / 30 dni, MoodHistory, "Najczęstsze uczucia"; no trends. "Zobacz kalendarz"
 * ([onOpenCalendar], D-097) opens the month calendar with ratings and visits.
 */
@Composable
internal fun RatingHistoryScreen(
    state: RatingHistoryUiState,
    onEvent: (RatingHistoryEvent) -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCalendar: () -> Unit = {},
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.rating_title_history),
            onBack = onBack,
            onHelp = onHelp,
            onProfile = onProfile,
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.section),
        ) {
            when (state) {
                RatingHistoryUiState.Loading -> {
                    PeriodSwitch(selected = HistoryPeriod.Week, onSelect = {})
                }

                is RatingHistoryUiState.Content -> {
                    PeriodSwitch(selected = state.period, onSelect = { onEvent(RatingHistoryEvent.SelectPeriod(it)) })
                    DaysSection(period = state.period, days = state.days)
                    FrequentFeelings(feelings = state.frequentFeelings)
                }

                is RatingHistoryUiState.Empty -> {
                    PeriodSwitch(selected = state.period, onSelect = { onEvent(RatingHistoryEvent.SelectPeriod(it)) })
                    DaysSection(period = state.period, days = state.days)
                    EmptyState(
                        title = stringResource(R.string.rating_history_empty_title),
                        body = stringResource(R.string.rating_history_empty_body),
                    )
                }
            }
            if (state != RatingHistoryUiState.Loading) {
                ThelpyButton(
                    text = stringResource(R.string.rating_history_open_calendar),
                    onClick = onOpenCalendar,
                    variant = ThelpyButtonVariant.Tonal,
                    icon = ThelpyIcons.Calendar,
                    fullWidth = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodSwitch(
    selected: HistoryPeriod,
    onSelect: (HistoryPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val periods = HistoryPeriod.entries
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        periods.forEachIndexed { index, period ->
            SegmentedButton(
                selected = period == selected,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = periods.size),
                colors =
                    SegmentedButtonDefaults.colors(
                        activeContainerColor = colors.primaryContainer,
                        activeContentColor = colors.onPrimaryContainer,
                        activeBorderColor = colors.outlineStrong,
                        inactiveContainerColor = colors.surface,
                        inactiveContentColor = colors.textPrimary,
                        inactiveBorderColor = colors.outlineStrong,
                    ),
            ) {
                Text(text = stringResource(period.labelRes), style = ThelpyTheme.typography.label)
            }
        }
    }
}

@Composable
private fun DaysSection(
    period: HistoryPeriod,
    days: List<RatingDay>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m)) {
        Text(
            text = stringResource(period.titleRes),
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        MoodHistory(
            days = dayMoods(period, days),
            mode = if (period == HistoryPeriod.Week) MoodHistoryMode.Week else MoodHistoryMode.Month,
        )
    }
}

@Composable
private fun FrequentFeelings(
    feelings: List<FeelingCount>,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        Text(
            text = stringResource(R.string.rating_history_frequent_title),
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (feelings.isEmpty()) {
            Text(
                text = stringResource(R.string.rating_history_no_feelings),
                style = ThelpyTheme.typography.body,
                color = ThelpyTheme.colors.textSecondary,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.s),
                verticalArrangement = Arrangement.spacedBy(spacing.s),
            ) {
                feelings.forEach { FeelingTag(it) }
            }
        }
    }
}

/** Read-only pill with a feeling and the number of days it was chosen (not a toggle, unlike EmotionChip). */
@Composable
private fun FeelingTag(
    feeling: FeelingCount,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.full
    val spacing = ThelpyTheme.spacing
    Row(
        modifier =
            modifier
                .heightIn(min = ThelpyTheme.sizes.chipHeight)
                .background(colors.surface, shape)
                .border(ThelpyTheme.sizes.border, colors.outlineStrong, shape)
                .padding(horizontal = spacing.l, vertical = spacing.s)
                .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = feelingLabel(feeling.key), style = ThelpyTheme.typography.label, color = colors.textPrimary)
        Text(
            text = polishPluralStringResource(R.plurals.rating_history_feeling_days, feeling.days, feeling.days),
            style = ThelpyTheme.typography.caption,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun dayMoods(
    period: HistoryPeriod,
    days: List<RatingDay>,
): List<DayMood> {
    val formatter = remember { DateTimeFormatter.ofPattern("EEEE d MMMM", PolishLocale) }
    return days.map { day ->
        DayMood(
            label =
                when (period) {
                    HistoryPeriod.Week -> stringResource(dayShortLabelRes(day.date.dayOfWeek))
                    HistoryPeriod.Month -> day.date.dayOfMonth.toString()
                },
            face = day.face,
            accessibilityLabel = day.date.format(formatter),
        )
    }
}

private val HistoryPeriod.labelRes: Int
    get() =
        when (this) {
            HistoryPeriod.Week -> R.string.rating_history_period_week
            HistoryPeriod.Month -> R.string.rating_history_period_month
        }

private val HistoryPeriod.titleRes: Int
    get() =
        when (this) {
            HistoryPeriod.Week -> R.string.rating_history_title_week
            HistoryPeriod.Month -> R.string.rating_history_title_month
        }

private val PolishLocale: Locale = Locale.forLanguageTag("pl-PL")

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun RatingHistoryScreenPreview() {
    ThelpyTheme {
        RatingHistoryScreen(
            state = RatingHistoryPreviewData.week(),
            onEvent = {},
            onBack = {},
            onHelp = {},
            onProfile = {},
        )
    }
}
