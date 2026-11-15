package pl.thelpy.feature.calendar

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.MoodCalendarDay
import pl.thelpy.core.designsystem.component.MoodCalendarLegend
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.DayOfWeek
import java.time.YearMonth

/** Kalendarz bound to its ViewModel; every exit leaves the screen through a callback. */
@Composable
internal fun CalendarRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onRateToday: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CalendarViewModel = hiltViewModel(),
) {
    SecureScreen() // Ratings and feelings are private: FLAG_SECURE like P14 (SPEC §12).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CalendarScreen(
        state = state,
        onEvent = { event ->
            when (event) {
                CalendarEvent.Back -> {
                    onBack()
                }

                CalendarEvent.OpenHelp -> {
                    onOpenHelp()
                }

                CalendarEvent.OpenProfile -> {
                    onOpenProfile()
                }

                CalendarEvent.RateToday -> {
                    onRateToday()
                }

                CalendarEvent.PreviousMonth, CalendarEvent.NextMonth, is CalendarEvent.SelectDay -> {
                    viewModel.onEvent(
                        event,
                    )
                }
            }
        },
        modifier = modifier,
    )
}

/**
 * Kalendarz (D-097): month grid (Monday first) with the face of each rated day and a marker on session days, today
 * ringed; the selected day's visits, rating and feelings below the grid. Calm empty state without any data.
 */
@Composable
internal fun CalendarScreen(
    state: CalendarUiState,
    onEvent: (CalendarEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.calendar_title),
            onBack = { onEvent(CalendarEvent.Back) },
            onHelp = { onEvent(CalendarEvent.OpenHelp) },
            onProfile = { onEvent(CalendarEvent.OpenProfile) },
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
                CalendarUiState.Loading -> {
                    Unit
                }

                is CalendarUiState.Empty -> {
                    EmptyState(
                        title = stringResource(R.string.calendar_empty_title),
                        body = stringResource(R.string.calendar_empty_body),
                        actionLabel = if (state.canRate) stringResource(R.string.calendar_rate_today) else null,
                        onAction = { onEvent(CalendarEvent.RateToday) },
                    )
                }

                is CalendarUiState.Content -> {
                    MonthSection(content = state, onEvent = onEvent)
                    val day = state.selectedDay
                    if (day == null) {
                        Text(
                            text = stringResource(R.string.calendar_details_hint),
                            style = ThelpyTheme.typography.body,
                            color = ThelpyTheme.colors.textSecondary,
                        )
                    } else {
                        DayDetails(
                            day = day,
                            canRate = day.isToday && state.canRateToday,
                            onRate = { onEvent(CalendarEvent.RateToday) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthSection(
    content: CalendarUiState.Content,
    onEvent: (CalendarEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        MonthHeader(
            month = content.month,
            canGoBack = content.canGoBack,
            canGoForward = content.canGoForward,
            onPrevious = { onEvent(CalendarEvent.PreviousMonth) },
            onNext = { onEvent(CalendarEvent.NextMonth) },
        )
        WeekdayHeader()
        MonthGrid(content = content, onSelect = { onEvent(CalendarEvent.SelectDay(it.date)) })
        MoodCalendarLegend(modifier = Modifier.padding(top = ThelpyTheme.spacing.s))
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors =
        IconButtonDefaults.iconButtonColors(
            contentColor = ThelpyTheme.colors.textPrimary,
            disabledContentColor = ThelpyTheme.colors.outline,
        )
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, enabled = canGoBack, colors = colors) {
            Icon(
                imageVector = ThelpyIcons.Previous,
                contentDescription = stringResource(R.string.calendar_previous_month),
            )
        }
        // A heading, and announced when the month changes.
        Text(
            text = monthTitle(month),
            style = ThelpyTheme.typography.title,
            color = ThelpyTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier =
                Modifier.weight(1f).semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
        )
        IconButton(onClick = onNext, enabled = canGoForward, colors = colors) {
            Icon(imageVector = ThelpyIcons.Next, contentDescription = stringResource(R.string.calendar_next_month))
        }
    }
}

/** "pn … nd"; hidden from screen readers, every day cell names its weekday. */
@Composable
private fun WeekdayHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
    ) {
        DayOfWeek.entries.forEach { day ->
            Text(
                text = stringResource(dayShortLabelRes(day)),
                style = ThelpyTheme.typography.caption,
                color = ThelpyTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthGrid(
    content: CalendarUiState.Content,
    onSelect: (CalendarDay) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    val leading =
        content.month
            .atDay(1)
            .dayOfWeek.value - DayOfWeek.MONDAY.value
    val cells: List<CalendarDay?> = List(leading) { null } + content.days
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        cells.chunked(DAYS_PER_WEEK).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        MoodCalendarDay(
                            day = day.date.dayOfMonth.toString(),
                            face = day.face,
                            session = day.visits.isNotEmpty(),
                            today = day.isToday,
                            selected = day.date == content.selected,
                            contentDescription = dayDescription(day),
                            onClick = { onSelect(day) },
                            showEmptyDot = !day.isFuture,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(DAYS_PER_WEEK - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** "czwartek 19 marca, dziś, Dość dobry, wizyta o 17:00". */
@Composable
private fun dayDescription(day: CalendarDay): String {
    val parts = mutableListOf(formatSpokenDay(day.date))
    if (day.isToday) parts += stringResource(R.string.calendar_cd_today)
    when {
        day.face != null -> parts += stringResource(faceLabelRes(day.face))
        !day.isFuture -> parts += stringResource(R.string.calendar_cd_no_rating)
    }
    day.visits.forEach { parts += stringResource(R.string.calendar_cd_visit, formatTime(it.time)) }
    return parts.joinToString(separator = ", ")
}

private const val DAYS_PER_WEEK = 7

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun CalendarScreenPreview() {
    ThelpyTheme {
        CalendarScreen(state = CalendarPreviewData.content(), onEvent = {})
    }
}

@Preview(name = "empty")
@Composable
private fun CalendarScreenEmptyPreview() {
    ThelpyTheme {
        CalendarScreen(state = CalendarUiState.Empty(canRate = true), onEvent = {})
    }
}
