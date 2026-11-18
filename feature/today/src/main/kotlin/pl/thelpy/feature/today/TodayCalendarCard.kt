package pl.thelpy.feature.today

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.thelpy.core.designsystem.component.DayMood
import pl.thelpy.core.designsystem.component.MoodHistory
import pl.thelpy.core.designsystem.component.WidgetCard
import pl.thelpy.core.designsystem.component.WidgetCardState
import pl.thelpy.core.designsystem.icon.ThelpyIcons

/** D-097: this week's faces with the session days marked, "Zobacz kalendarz" opens the month calendar. */
@Composable
internal fun CalendarCard(
    week: List<TodayWeekDay>,
    onEvent: (TodayEvent) -> Unit,
) {
    val days =
        week.map { day ->
            DayMood(
                label = stringResource(dayShortLabelRes(day.date.dayOfWeek)),
                face = day.face,
                accessibilityLabel = formatSpokenDay(day.date),
                session = day.session,
            )
        }
    WidgetCard(
        icon = ThelpyIcons.Calendar,
        title = stringResource(R.string.today_calendar_title),
        state = WidgetCardState.Empty,
        meta = stringResource(R.string.today_calendar_meta),
        actionLabel = stringResource(R.string.today_calendar_action),
        onAction = { onEvent(TodayEvent.OpenCalendar) },
        content = { MoodHistory(days = days) },
    )
}
