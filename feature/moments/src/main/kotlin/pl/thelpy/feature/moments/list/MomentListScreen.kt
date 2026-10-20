package pl.thelpy.feature.moments.list

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.MomentCard
import pl.thelpy.core.designsystem.component.MomentCardStatus
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.feature.moments.R
import pl.thelpy.feature.moments.common.dayLabel
import pl.thelpy.feature.moments.common.feelingLabels
import pl.thelpy.feature.moments.common.formatTime
import pl.thelpy.feature.moments.common.toCardSource
import java.time.LocalDate
import java.time.LocalTime

/** P17 destination: wires [MomentListViewModel] to [MomentListScreen]. */
@Composable
internal fun MomentListRoute(
    onBack: () -> Unit,
    onDescribe: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MomentListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val describe by rememberUpdatedState(onDescribe)
    val openDetail by rememberUpdatedState(onOpenDetail)
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is MomentListEffect.OpenDescribe -> describe(effect.id)
                is MomentListEffect.OpenDetail -> openDetail(effect.id)
            }
        }
    }
    MomentListScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onOpenSettings = onOpenSettings,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
    )
}

/**
 * P17 Momenty (SPEC §5.2): filter "Do opisu / Wszystkie", gear → P19, MomentCards grouped by day, the learning banner
 * while the watch learns. Stateless. Temporary standalone screen until T-050 moves it into the Notes tab.
 */
@Composable
internal fun MomentListScreen(
    state: MomentListUiState,
    onEvent: (MomentListEvent) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.moments_title_list),
            onBack = onBack,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
        when (state) {
            MomentListUiState.Loading -> {
                Box(modifier = Modifier.weight(1f))
            }

            is MomentListUiState.Empty -> {
                MomentList(
                    filter = null,
                    learning = state.learning,
                    onEvent = onEvent,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.weight(1f),
                ) {
                    item {
                        EmptyState(
                            title = stringResource(R.string.moments_empty_title),
                            body = stringResource(R.string.moments_empty_body),
                        )
                    }
                }
            }

            is MomentListUiState.Content -> {
                MomentList(
                    filter = state.filter,
                    learning = state.learning,
                    onEvent = onEvent,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.weight(1f),
                ) {
                    if (state.days.isEmpty()) {
                        item {
                            EmptyState(
                                title = stringResource(R.string.moments_all_described_title),
                                body = stringResource(R.string.moments_all_described_body),
                                actionLabel = stringResource(R.string.moments_show_all),
                                onAction = { onEvent(MomentListEvent.FilterSelected(MomentFilter.ALL)) },
                            )
                        }
                    }
                    state.days.forEach { day ->
                        item(key = "day-${day.date}") {
                            DayHeader(date = day.date, today = state.today)
                        }
                        items(day.moments, key = { it.id }) { moment ->
                            MomentListCard(
                                item = moment,
                                onClick = { onEvent(MomentListEvent.MomentClicked(moment.id)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MomentList(
    filter: MomentFilter?,
    learning: LearningPeriod?,
    onEvent: (MomentListEvent) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val spacing = ThelpyTheme.spacing
    LazyColumn(
        modifier = modifier.fillMaxWidth().navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.cardGap),
    ) {
        item(key = "controls") {
            ListControls(
                filter = filter,
                onSelectFilter = { onEvent(MomentListEvent.FilterSelected(it)) },
                onOpenSettings = onOpenSettings,
            )
        }
        if (learning != null) {
            item(key = "learning") {
                ThelpyBanner(
                    text = pluralStringResource(R.plurals.moments_learning_banner, learning.days, learning.days),
                    tone = BannerTone.Learning,
                )
            }
        }
        content()
    }
}

@Composable
private fun ListControls(
    filter: MomentFilter?,
    onSelectFilter: (MomentFilter) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (filter != null) {
            FilterRow(filter = filter, onSelect = onSelectFilter, modifier = Modifier.weight(1f))
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = ThelpyIcons.Settings,
                contentDescription = stringResource(R.string.moments_action_settings),
                tint = ThelpyTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun FilterRow(
    filter: MomentFilter,
    onSelect: (MomentFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.moments_filter_label)
    val options = MomentFilter.entries
    SingleChoiceSegmentedButtonRow(modifier = modifier.semantics { contentDescription = label }) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == filter,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                label = {
                    Text(
                        text =
                            stringResource(
                                when (option) {
                                    MomentFilter.TO_DESCRIBE -> R.string.moments_filter_to_describe
                                    MomentFilter.ALL -> R.string.moments_filter_all
                                },
                            ),
                        style = ThelpyTheme.typography.label,
                    )
                },
            )
        }
    }
}

@Composable
private fun DayHeader(
    date: LocalDate,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    Text(
        text = dayLabel(date, today),
        style = ThelpyTheme.typography.titleSmall,
        color = ThelpyTheme.colors.textSecondary,
        modifier = modifier.padding(top = ThelpyTheme.spacing.s).semantics { heading() },
    )
}

@Composable
private fun MomentListCard(
    item: MomentListItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MomentCard(
        time = formatTime(item.time),
        source = item.source.toCardSource(),
        status =
            when {
                item.toDescribe -> MomentCardStatus.ToDescribe
                item.takeToSession -> MomentCardStatus.ForSession
                else -> MomentCardStatus.Described
            },
        note = item.description,
        feelings = feelingLabels(item.feelings),
        onClick = onClick,
        modifier = modifier,
    )
}

internal object MomentListPreviewData {
    val today: LocalDate = LocalDate.of(2026, 3, 2)

    val list: MomentListUiState.Content =
        MomentListUiState.Content(
            filter = MomentFilter.ALL,
            days =
                listOf(
                    MomentDay(
                        date = today,
                        moments =
                            listOf(
                                MomentListItem(
                                    id = "m-3",
                                    time = LocalTime.of(14, 32),
                                    source = MomentSource.WATCH,
                                    toDescribe = true,
                                    takeToSession = false,
                                    description = null,
                                    feelings = emptySet(),
                                ),
                                MomentListItem(
                                    id = "m-2",
                                    time = LocalTime.of(8, 15),
                                    source = MomentSource.MANUAL,
                                    toDescribe = false,
                                    takeToSession = true,
                                    description = "Zatłoczony tramwaj, spóźnienie na spotkanie.",
                                    feelings = setOf(Feelings.UNEASE, Feelings.FRUSTRATION),
                                ),
                            ),
                    ),
                    MomentDay(
                        date = today.minusDays(1),
                        moments =
                            listOf(
                                MomentListItem(
                                    id = "m-1",
                                    time = LocalTime.of(19, 40),
                                    source = MomentSource.WATCH,
                                    toDescribe = false,
                                    takeToSession = false,
                                    description = "Rozmowa telefoniczna z rodziną.",
                                    feelings = setOf(Feelings.TIREDNESS),
                                ),
                            ),
                    ),
                ),
            toDescribeCount = 1,
            learning = null,
            today = today,
        )

    val empty: MomentListUiState.Empty = MomentListUiState.Empty(learning = null)

    val learning: MomentListUiState.Content =
        MomentListUiState.Content(
            filter = MomentFilter.TO_DESCRIBE,
            days =
                listOf(
                    MomentDay(
                        today,
                        list.days
                            .first()
                            .moments
                            .take(1),
                    ),
                ),
            toDescribeCount = 1,
            learning = LearningPeriod(days = 7),
            today = today,
        )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentListPreview() {
    ThelpyTheme {
        MomentListScreen(
            state = MomentListPreviewData.list,
            onEvent = {},
            onBack = {},
            onOpenSettings = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentListEmptyPreview() {
    ThelpyTheme {
        MomentListScreen(
            state = MomentListPreviewData.empty,
            onEvent = {},
            onBack = {},
            onOpenSettings = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentListLearningPreview() {
    ThelpyTheme {
        MomentListScreen(
            state = MomentListPreviewData.learning,
            onEvent = {},
            onBack = {},
            onOpenSettings = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}
