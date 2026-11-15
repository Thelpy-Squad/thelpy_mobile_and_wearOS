package pl.thelpy.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import pl.thelpy.core.designsystem.component.MoodGlyph
import pl.thelpy.core.designsystem.component.WidgetCard
import pl.thelpy.core.designsystem.component.WidgetCardState
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** The selected day below the grid: visits, the rating face and feelings, "Oceń dzień" for today. */
@Composable
internal fun DayDetails(
    day: CalendarDay,
    canRate: Boolean,
    onRate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    WidgetCard(
        icon = ThelpyIcons.Calendar,
        title = formatDayTitle(day.date),
        meta = if (day.isToday) stringResource(R.string.calendar_details_today) else null,
        state = WidgetCardState.Empty,
        actionLabel = if (canRate) stringResource(R.string.calendar_rate_today) else null,
        onAction = onRate,
        modifier = modifier,
    ) {
        day.visits.forEach { visit ->
            DetailRow(
                text = stringResource(R.string.calendar_visit, formatTime(visit.time), visit.durationMinutes),
            ) {
                Icon(imageVector = ThelpyIcons.Session, contentDescription = null, tint = colors.primary)
            }
        }
        val face = day.face
        when {
            face != null -> {
                DetailRow(text = stringResource(R.string.calendar_rating, stringResource(faceLabelRes(face)))) {
                    MoodGlyph(face = face)
                }
                if (day.feelings.isNotEmpty()) FeelingTags(feelings = day.feelings)
            }

            day.isToday -> {
                SecondaryText(stringResource(R.string.calendar_no_rating_today))
            }

            day.isFuture -> {
                if (day.visits.isEmpty()) SecondaryText(stringResource(R.string.calendar_future_day))
            }

            else -> {
                SecondaryText(stringResource(R.string.calendar_no_rating_past))
            }
        }
    }
}

@Composable
private fun DetailRow(
    text: String,
    modifier: Modifier = Modifier,
    mark: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
    ) {
        mark()
        Text(text = text, style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textPrimary)
    }
}

@Composable
private fun SecondaryText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = ThelpyTheme.typography.body,
        color = ThelpyTheme.colors.textSecondary,
        modifier = modifier,
    )
}

/** The day's feelings as read-only pills (not toggles, like the P14 "Najczęstsze uczucia"). */
@Composable
private fun FeelingTags(
    feelings: List<String>,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.full
    val title = stringResource(R.string.calendar_feelings)
    val labels = feelings.map { feelingLabel(it) }
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(spacing.s),
    ) {
        Text(text = title, style = ThelpyTheme.typography.label, color = colors.textSecondary)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.s),
            verticalArrangement = Arrangement.spacedBy(spacing.s),
        ) {
            labels.forEach { label ->
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = ThelpyTheme.sizes.chipHeight)
                            .background(colors.surface, shape)
                            .border(ThelpyTheme.sizes.border, colors.outlineStrong, shape)
                            .padding(horizontal = spacing.l, vertical = spacing.s),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = label, style = ThelpyTheme.typography.label, color = colors.textPrimary)
                }
            }
        }
    }
}
