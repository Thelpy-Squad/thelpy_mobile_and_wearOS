package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * The [MoodHistory] glyph on its own (C09, D-097): a small face for a rating 1–5 in `primary`, a small dot for a day
 * without rating. Decorative: the caller describes the day for screen readers.
 */
@Composable
public fun MoodGlyph(
    face: Int?,
    modifier: Modifier = Modifier,
) {
    require(face == null || face in FACE_SCALE_MIN..FACE_SCALE_MAX) { "face must be in 1..5 or null, was $face" }
    val colors = ThelpyTheme.colors
    Canvas(modifier = modifier.size(CalendarGlyphSize)) { drawMoodGlyph(face, colors) }
}

/**
 * One day of a month calendar (C09 family, D-097): the day number, the [MoodGlyph] of its rating ([face]; `null` = no
 * rating, shown as a dot only when [showEmptyDot], e.g. not for future days) and a [SessionMarker] on a [session]
 * day. [today] gets a `primary` ring, [selected] a `primaryContainer` fill. The whole cell is one selectable stop
 * labelled with [contentDescription] (the caller says the date, the rating and the visit in words); at least
 * 48 × 48 dp.
 */
@Composable
@Suppress("LongParameterList") // One flag per visual state of the day.
public fun MoodCalendarDay(
    day: String,
    face: Int?,
    session: Boolean,
    today: Boolean,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showEmptyDot: Boolean = true,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.small
    Column(
        modifier =
            modifier
                .heightIn(min = ThelpyTheme.sizes.minTouchTarget)
                .clip(shape)
                .background(if (selected) colors.primaryContainer else colors.surface, shape)
                .then(if (today) Modifier.border(TodayRingWidth, colors.primary, shape) else Modifier)
                .selectable(selected = selected, onClick = onClick)
                .clearAndSetSemantics { this.contentDescription = contentDescription }
                .padding(vertical = ThelpyTheme.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
    ) {
        Text(
            text = day,
            style = ThelpyTheme.typography.caption,
            fontWeight = if (today) FontWeight.SemiBold else null,
            color = if (selected) colors.onPrimaryContainer else colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        if (face != null || showEmptyDot) {
            MoodGlyph(face = face)
        } else {
            Spacer(Modifier.size(CalendarGlyphSize))
        }
        SessionMarker(visible = session)
    }
}

/** What the marks of [MoodCalendarDay] mean: a face (rating), a dot (no rating) and the visit marker. */
@Composable
public fun MoodCalendarLegend(modifier: Modifier = Modifier) {
    val spacing = ThelpyTheme.spacing
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.l),
        verticalArrangement = Arrangement.spacedBy(spacing.s),
    ) {
        LegendItem(label = stringResource(R.string.ds_mood_calendar_legend_rating)) { MoodGlyph(face = FACE_SCALE_MAX) }
        LegendItem(label = stringResource(R.string.ds_mood_calendar_legend_no_rating)) { MoodGlyph(face = null) }
        LegendItem(label = stringResource(R.string.ds_mood_calendar_legend_session)) { SessionMarker(visible = true) }
    }
}

@Composable
private fun LegendItem(
    label: String,
    modifier: Modifier = Modifier,
    mark: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
    ) {
        Box(modifier = Modifier.size(CalendarGlyphSize), contentAlignment = Alignment.Center) { mark() }
        Text(text = label, style = ThelpyTheme.typography.caption, color = ThelpyTheme.colors.textSecondary)
    }
}

/**
 * Visit marker: a short `primary` pill (a shape, not only a color, and unlike the round no-rating dot). Invisible
 * markers keep their space so rows line up.
 */
@Composable
internal fun SessionMarker(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = ThelpyTheme.colors.primary
    Box(
        modifier =
            modifier
                .size(SessionMarkerWidth, SessionMarkerHeight)
                .then(if (visible) Modifier.background(color, ThelpyTheme.shapes.full) else Modifier),
    )
}

// Component-intrinsic sizes, no SPEC token (like the MoodHistory glyphs).
private val CalendarGlyphSize = 24.dp
private val SessionMarkerWidth = 14.dp
private val SessionMarkerHeight = 4.dp
private val TodayRingWidth = 2.dp

/** A week of calendar cells: rated, unrated, today (selected, with a visit) and future days. */
@Composable
internal fun MoodCalendarShowcase(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
            SampleCalendarWeek.forEach { day ->
                MoodCalendarDay(
                    day = day.day.toString(),
                    face = day.face,
                    session = day.session,
                    today = day.today,
                    selected = day.today,
                    contentDescription = "${day.day} marca",
                    onClick = {},
                    showEmptyDot = !day.future,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        MoodCalendarLegend()
    }
}

private data class SampleCalendarDay(
    val day: Int,
    val face: Int?,
    val session: Boolean = false,
    val today: Boolean = false,
    val future: Boolean = false,
)

private val SampleCalendarWeek: List<SampleCalendarDay> =
    listOf(
        SampleCalendarDay(23, 3),
        SampleCalendarDay(24, 2),
        SampleCalendarDay(25, null),
        SampleCalendarDay(26, 4, session = true),
        SampleCalendarDay(27, 5),
        SampleCalendarDay(28, null, today = true),
        SampleCalendarDay(29, null, session = true, future = true),
    )

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MoodCalendarPreview() {
    ThelpyPreviewBackdrop {
        MoodCalendarShowcase(Modifier.padding(ThelpyTheme.spacing.s))
    }
}
