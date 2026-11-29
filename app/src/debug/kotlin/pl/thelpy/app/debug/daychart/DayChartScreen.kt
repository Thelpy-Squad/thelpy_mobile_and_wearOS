@file:Suppress("TooManyFunctions") // The screen's pieces: small composables of one screen.

package pl.thelpy.app.debug.daychart

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.app.R
import pl.thelpy.app.debug.ModelSignal
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.designsystem.component.ThelpyBottomSheet
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// "Wykres dnia" screen (debug menu, arousal field test): the day picker, the zoom controls, the chart, its legend and
// summary, and the bottom sheets of a tapped marker. Stateless apart from the route; every choice goes to the view
// model.

private const val HOUR_MS = 3_600_000L
private const val LEGEND_SWATCH_RING = 1.5f
private val POLISH: Locale = Locale.forLanguageTag("pl")
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", POLISH)
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", POLISH).withZone(WARSAW_ZONE)
private val TIME_SECONDS_FORMAT: DateTimeFormatter =
    DateTimeFormatter
        .ofPattern(
            "HH:mm:ss",
            POLISH,
        ).withZone(WARSAW_ZONE)

/** The day as the picker and the chart's description read it: "czwartek, 5 marca 2026". */
internal fun dayChartDate(day: LocalDate): String = DATE_FORMAT.format(day)

/** The day chart wired to [DayChartViewModel]. */
@Composable
internal fun DayChartRoute(
    viewModel: DayChartViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.onEvent(DayChartEvent.Opened) }
    DayChartScreen(state = state, onEvent = viewModel::onEvent, onBack = onBack, modifier = modifier)
}

/** The day chart: picker, mode and zoom, chart, legend, summary; a marker opens its bottom sheet. */
@Composable
internal fun DayChartScreen(
    state: DayChartUiState,
    onEvent: (DayChartEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Box(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            ThelpyTopBar(
                title = stringResource(R.string.debug_day_chart_title),
                onBack = onBack,
                showHelp = false,
                showProfile = false,
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(WindowInsets.navigationBars.asPaddingValues())
                        .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
                verticalArrangement = Arrangement.spacedBy(spacing.m),
            ) {
                when (state) {
                    is DayChartUiState.Loading -> {
                        DayPicker(state.day, state.isToday, canGoNext = !state.isToday, onEvent = onEvent)
                        Caption(stringResource(R.string.debug_day_chart_loading))
                    }

                    is DayChartUiState.Error -> {
                        DayPicker(state.day, state.isToday, state.canGoNext, onEvent)
                        Caption(stringResource(R.string.debug_day_chart_error))
                    }

                    is DayChartUiState.Content -> {
                        DayContent(state, onEvent)
                    }
                }
            }
        }
        if (state is DayChartUiState.Content) {
            Sheets(state, onDismiss = { onEvent(DayChartEvent.DismissSelection) })
        }
    }
}

@Composable
private fun DayContent(
    state: DayChartUiState.Content,
    onEvent: (DayChartEvent) -> Unit,
) {
    val data = state.data
    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m)) {
        DayPicker(data.day, state.isToday, state.canGoNext, onEvent)
        ModeRow(state.mode, onEvent)
        if (state.mode == ChartMode.ZOOM) ZoomRow(state.windowStartMs, onEvent)
        ChartSummary(data)
        if (data.points.isEmpty() && data.surveys.isEmpty()) {
            Caption(stringResource(R.string.debug_day_chart_empty))
        } else {
            DayChartCanvas(
                data = data,
                mode = state.mode,
                windowStartMs = state.windowStartMs,
                onEvent = onEvent,
            )
            ChartLegend()
            Caption(stringResource(R.string.debug_day_chart_hint))
        }
    }
}

@Composable
private fun DayPicker(
    day: LocalDate,
    isToday: Boolean,
    canGoNext: Boolean,
    onEvent: (DayChartEvent) -> Unit,
) {
    val formatted = dayChartDate(day)
    val label = if (isToday) stringResource(R.string.debug_day_chart_date_today, formatted) else formatted
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StepButton(
            text = "‹",
            description = stringResource(R.string.debug_day_chart_previous_day),
            enabled = true,
            onClick = { onEvent(DayChartEvent.PreviousDay) },
        )
        Text(
            text = label,
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        StepButton(
            text = "›",
            description = stringResource(R.string.debug_day_chart_next_day),
            enabled = canGoNext,
            onClick = { onEvent(DayChartEvent.NextDay) },
        )
    }
}

/** A day step button: 48 dp touch target, disabled (and dimmed) when there is no next day. */
@Composable
private fun StepButton(
    text: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThelpyTheme.colors
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            text = text,
            style = ThelpyTheme.typography.titleSmall,
            color = if (enabled) colors.textPrimary else colors.textSecondary,
        )
    }
}

@Composable
private fun ModeRow(
    mode: ChartMode,
    onEvent: (DayChartEvent) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s), modifier = Modifier.fillMaxWidth()) {
        ModeChip(
            text = stringResource(R.string.debug_day_chart_mode_full_day),
            selected = mode == ChartMode.FULL_DAY,
            onClick = { onEvent(DayChartEvent.SetMode(ChartMode.FULL_DAY)) },
            modifier = Modifier.weight(1f),
        )
        ModeChip(
            text = stringResource(R.string.debug_day_chart_mode_zoom),
            selected = mode == ChartMode.ZOOM,
            onClick = { onEvent(DayChartEvent.SetMode(ChartMode.ZOOM)) },
            modifier = Modifier.weight(1f),
        )
    }
}

/** One mode of the chart: a selectable pill, 48 dp high. */
@Composable
private fun ModeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Surface(
        onClick = onClick,
        modifier =
            modifier.defaultMinSize(minHeight = ThelpyTheme.sizes.minTouchTarget).semantics {
                this.selected =
                    selected
            },
        shape = ThelpyTheme.shapes.medium,
        color = if (selected) colors.primary else colors.surface,
        contentColor = if (selected) colors.onPrimary else colors.textPrimary,
        border = BorderStroke(ThelpyTheme.sizes.border, colors.outline),
    ) {
        Box(
            modifier = Modifier.defaultMinSize(minHeight = ThelpyTheme.sizes.minTouchTarget),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = ThelpyTheme.typography.bodySmall,
                color = if (selected) colors.onPrimary else colors.textPrimary,
            )
        }
    }
}

/** The two-hour window: "‹ 1 h", its time range, "1 h ›". */
@Composable
private fun ZoomRow(
    windowStartMs: Long,
    onEvent: (DayChartEvent) -> Unit,
) {
    val start = Instant.ofEpochMilli(windowStartMs)
    val end = Instant.ofEpochMilli(windowStartMs + ZOOM_WINDOW_MS)
    val earlier = stringResource(R.string.debug_day_chart_earlier_hour)
    val later = stringResource(R.string.debug_day_chart_later_hour)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = { onEvent(DayChartEvent.ShiftWindow(-HOUR_MS)) },
            modifier =
                Modifier
                    .defaultMinSize(minHeight = ThelpyTheme.sizes.minTouchTarget)
                    .semantics { contentDescription = earlier },
        ) {
            Text(
                text = stringResource(R.string.debug_day_chart_earlier_hour_label),
                style = ThelpyTheme.typography.bodySmall,
            )
        }
        Text(
            text = stringResource(R.string.debug_day_chart_window, TIME_FORMAT.format(start), TIME_FORMAT.format(end)),
            style = ThelpyTheme.typography.bodySmall,
            color = ThelpyTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = { onEvent(DayChartEvent.ShiftWindow(HOUR_MS)) },
            modifier =
                Modifier
                    .defaultMinSize(minHeight = ThelpyTheme.sizes.minTouchTarget)
                    .semantics { contentDescription = later },
        ) {
            Text(
                text = stringResource(R.string.debug_day_chart_later_hour_label),
                style = ThelpyTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ChartSummary(data: DayChartData) {
    Caption(
        stringResource(
            R.string.debug_day_chart_summary,
            data.verdictCount,
            data.hrCount,
            data.signals.size,
            data.surveys.size,
        ),
    )
}

/** The key of the chart: the shading, the gaps, and the two marker kinds (filled or hollow). */
@Composable
private fun ChartLegend() {
    val colors = ThelpyTheme.colors
    val spacing = ThelpyTheme.spacing
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.s),
    ) {
        LegendItem(stringResource(R.string.debug_day_chart_legend_not_worn)) {
            ShadeSwatch(hatched = true, fill = null)
        }
        LegendItem(stringResource(R.string.debug_day_chart_legend_off_wrist)) {
            ShadeSwatch(hatched = false, fill = colors.secondary.copy(alpha = OFF_WRIST_SHADE_ALPHA))
        }
        LegendItem(stringResource(R.string.debug_day_chart_legend_no_data)) {
            ShadeSwatch(hatched = false, fill = null)
        }
        LegendItem(stringResource(R.string.debug_day_chart_legend_signal)) {
            MarkerSwatch(color = colors.accent, filled = true)
        }
        LegendItem(stringResource(R.string.debug_day_chart_legend_survey)) {
            MarkerSwatch(color = colors.textPrimary, filled = false)
        }
    }
}

/**
 * The swatch of a shade, drawn as the chart draws it: hatched for a stretch not worn, filled with [fill] for one off the
 * wrist, blank with an outline for no data.
 */
@Composable
private fun ShadeSwatch(
    hatched: Boolean,
    fill: Color?,
) {
    val colors = ThelpyTheme.colors
    Canvas(modifier = Modifier.size(ThelpyTheme.spacing.m).border(ThelpyTheme.sizes.border, colors.outline)) {
        if (hatched) {
            drawHatching(0f, 0f, size.width, size.height, colors.outlineStrong.copy(alpha = NOT_WORN_HATCH_ALPHA))
        }
        fill?.let { drawRect(it) }
    }
}

/** The swatch of a marker: a dot, filled when the marker is complete, hollow otherwise. */
@Composable
private fun MarkerSwatch(
    color: Color,
    filled: Boolean,
) {
    val colors = ThelpyTheme.colors
    Box(
        modifier =
            Modifier
                .size(ThelpyTheme.spacing.m)
                .then(if (filled) Modifier.background(color, CircleShape) else Modifier)
                .border(
                    if (filled) ThelpyTheme.sizes.border else LEGEND_SWATCH_RING.dp,
                    if (filled) colors.outline else color,
                    CircleShape,
                ),
    )
}

@Composable
private fun LegendItem(
    text: String,
    swatch: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
    ) {
        swatch()
        Text(text = text, style = ThelpyTheme.typography.bodySmall, color = ThelpyTheme.colors.textPrimary)
    }
}

@Composable
private fun Caption(text: String) {
    Text(text = text, style = ThelpyTheme.typography.bodySmall, color = ThelpyTheme.colors.textSecondary)
}

/** The bottom sheet of the selected marker: at most one of the two is set. */
@Composable
private fun Sheets(
    state: DayChartUiState.Content,
    onDismiss: () -> Unit,
) {
    state.selectedSignal?.let { signal ->
        ThelpyBottomSheet(
            onDismissRequest = onDismiss,
            title = stringResource(R.string.debug_day_chart_signal_title),
        ) {
            SignalDetails(signal)
        }
    }
    state.selectedSurvey?.let { survey ->
        ThelpyBottomSheet(
            onDismissRequest = onDismiss,
            title = stringResource(R.string.debug_day_chart_survey_title),
        ) {
            SurveyDetails(survey)
        }
    }
}

/** The body of the signal sheet: its time, probability and the stages that kept it. */
@Composable
internal fun SignalDetails(
    signal: ModelSignal,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Caption(stringResource(R.string.debug_day_chart_time, TIME_SECONDS_FORMAT.format(signal.t)))
        Caption(
            stringResource(
                R.string.debug_day_chart_signal_probability,
                signal.probability?.let { dayChartDecimal(it, PROBABILITY_DIGITS) }
                    ?: stringResource(R.string.debug_menu_model_no_rate),
            ),
        )
        Caption(stringResource(R.string.debug_day_chart_signal_persistence, yesNo(signal.persistence)))
        Caption(stringResource(R.string.debug_day_chart_signal_mute, yesNo(signal.mutePersistence)))
        Caption(stringResource(R.string.debug_day_chart_signal_cooldown, yesNo(signal.mutePersistenceCooldown)))
    }
}

/** The body of the survey sheet: its time, trigger, and the answer or "no answer". */
@Composable
internal fun SurveyDetails(
    survey: SurveyMarker,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Caption(stringResource(R.string.debug_day_chart_time, TIME_FORMAT.format(Instant.ofEpochMilli(survey.tMs))))
        Caption(stringResource(R.string.debug_day_chart_survey_trigger, stringResource(triggerLabel(survey.trigger))))
        if (survey.answered) {
            Caption(stringResource(R.string.debug_day_chart_survey_arousal, survey.arousal?.toString() ?: NO_VALUE))
            Caption(stringResource(R.string.debug_day_chart_survey_valence, survey.valence?.toString() ?: NO_VALUE))
            val answeredAt = survey.answeredAtMs?.let { TIME_FORMAT.format(Instant.ofEpochMilli(it)) } ?: NO_VALUE
            Caption(stringResource(R.string.debug_day_chart_survey_answered, answeredAt))
        } else {
            Caption(stringResource(R.string.debug_day_chart_survey_unanswered))
        }
    }
}

private fun triggerLabel(trigger: SurveyTrigger): Int =
    when (trigger) {
        SurveyTrigger.RANDOM -> R.string.debug_day_chart_trigger_random
        SurveyTrigger.ALERT -> R.string.debug_day_chart_trigger_alert
        SurveyTrigger.MANUAL -> R.string.debug_day_chart_trigger_manual
        SurveyTrigger.MODEL -> R.string.debug_day_chart_trigger_model
    }

@Composable
private fun yesNo(value: Boolean): String =
    stringResource(if (value) R.string.debug_menu_model_yes else R.string.debug_menu_model_no)

private const val NO_VALUE = "—"
private const val PROBABILITY_DIGITS = 2

/** A number with a Polish decimal comma and [digits] decimals: "0,57", "0,51". */
internal fun dayChartDecimal(
    value: Double,
    digits: Int,
): String = String.format(POLISH, "%.${digits}f", value)

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DayChartScreenPreview() {
    ThelpyTheme { DayChartScreen(state = sampleDayChartContent(), onEvent = {}, onBack = {}) }
}

@Preview(name = "zoom")
@Composable
private fun DayChartScreenZoomPreview() {
    ThelpyTheme { DayChartScreen(state = sampleDayChartContent(mode = ChartMode.ZOOM), onEvent = {}, onBack = {}) }
}

@Preview(name = "signal sheet")
@Preview(name = "signal sheet dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "signal sheet font 2x", fontScale = 2f)
@Composable
private fun SignalDetailsPreview() {
    ThelpyTheme { SignalDetails(sampleDayChartData().signals.first()) }
}

@Preview(name = "survey sheet")
@Preview(name = "survey sheet dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "survey sheet font 2x", fontScale = 2f)
@Composable
private fun SurveyDetailsPreview() {
    ThelpyTheme { SurveyDetails(sampleDayChartData().surveys.first()) }
}
