@file:Suppress("TooManyFunctions") // The debug menu sections, one composable each, with their small helpers.

package pl.thelpy.app.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import pl.thelpy.app.R
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.designsystem.component.EmotionChip
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonSize
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ToggleRow
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Sections of the debug menu (T-028), stateless; previews and screenshots live with DebugMenuScreen.

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun Caption(text: String) {
    Text(text = text, style = ThelpyTheme.typography.bodySmall, color = ThelpyTheme.colors.textSecondary)
}

@Composable
private fun Options(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
    ) { content() }
}

@Composable
internal fun ApiSection(
    api: DebugApiSection,
    onEvent: (DebugMenuEvent) -> Unit,
) {
    Section(title = stringResource(R.string.debug_menu_api)) {
        Caption(stringResource(R.string.debug_menu_api_scenario))
        Options {
            api.scenarios.forEach { scenario ->
                EmotionChip(
                    label = scenario,
                    selected = scenario == api.scenario,
                    onClick = { onEvent(DebugMenuEvent.SelectScenario(scenario)) },
                )
            }
        }
        Caption(stringResource(R.string.debug_menu_api_latency))
        Options {
            api.latencyOptionsMs.forEach { latency ->
                EmotionChip(
                    label = stringResource(R.string.debug_menu_latency_ms, latency),
                    selected = latency == api.latencyMs,
                    onClick = { onEvent(DebugMenuEvent.SelectLatency(latency)) },
                )
            }
        }
        Caption(stringResource(R.string.debug_menu_api_error))
        Options {
            ForcedError.entries.forEach { error ->
                EmotionChip(
                    label = stringResource(error.labelRes()),
                    selected = error == api.forcedError,
                    onClick = { onEvent(DebugMenuEvent.SelectForcedError(error)) },
                )
            }
        }
    }
}

@Composable
internal fun SensorSection(
    sensors: DebugSensorSection,
    onEvent: (DebugMenuEvent) -> Unit,
) {
    Section(title = stringResource(R.string.debug_menu_sensors)) {
        ToggleRow(
            title = stringResource(R.string.debug_menu_watch_connected),
            checked = sensors.watchConnected,
            onCheckedChange = { onEvent(DebugMenuEvent.SetWatchConnected(it)) },
        )
        Caption(sensors.simulation.describe())
        Options {
            sensors.scenarios.forEach { scenario ->
                ThelpyButton(
                    text = stringResource(R.string.debug_menu_play, scenario),
                    onClick = { onEvent(DebugMenuEvent.PlaySensorScenario(scenario)) },
                    variant = ThelpyButtonVariant.Tonal,
                    size = ThelpyButtonSize.Small,
                )
            }
            if (sensors.simulation is SensorSimulationState.Running) {
                ThelpyButton(
                    text = stringResource(R.string.debug_menu_stop),
                    onClick = { onEvent(DebugMenuEvent.StopSensorScenario) },
                    variant = ThelpyButtonVariant.Text,
                    size = ThelpyButtonSize.Small,
                )
            }
        }
    }
}

@Composable
private fun SensorSimulationState.describe(): String =
    when (this) {
        SensorSimulationState.Idle -> {
            stringResource(R.string.debug_menu_sensors_idle)
        }

        is SensorSimulationState.Running -> {
            stringResource(R.string.debug_menu_sensors_running, scenario, sentBatches, totalBatches)
        }

        is SensorSimulationState.Finished -> {
            stringResource(R.string.debug_menu_sensors_finished, scenario, storedBatches)
        }
    }

/**
 * "Dane z zegarka" (arousal test): how many raw watch files the phone holds and how big, then the recent deliveries,
 * one row each. Metadata only; the times are in [zone] (Europe/Warsaw). Loading and empty are both one caption line, so
 * the rows below do not move when the first rows arrive.
 */
@Composable
internal fun WatchFilesSection(
    section: DebugWatchFilesSection,
    zone: ZoneId = WARSAW_ZONE,
) {
    val totals = section.totals
    Section(title = stringResource(R.string.debug_menu_watch_files)) {
        val last = totals?.lastReceivedAt
        when {
            totals == null -> {
                Caption(stringResource(R.string.debug_menu_watch_files_loading))
            }

            totals.count == 0 || last == null -> {
                Caption(stringResource(R.string.debug_menu_watch_files_empty))
            }

            else -> {
                Text(
                    text =
                        stringResource(
                            R.string.debug_menu_watch_files_summary,
                            totals.count,
                            formatMb(totals.bytes),
                            formatArrival(last, section.today, zone, "HH:mm"),
                        ),
                    style = ThelpyTheme.typography.body,
                    color = ThelpyTheme.colors.textPrimary,
                )
                Caption(stringResource(R.string.debug_menu_watch_files_log))
                section.deliveries.forEach { delivery ->
                    Text(
                        text =
                            pluralStringResource(
                                R.plurals.debug_menu_watch_delivery,
                                delivery.fileCount,
                                formatArrival(delivery.arrivedAt, section.today, zone, "HH:mm:ss"),
                                delivery.fileCount,
                                formatWindows(delivery.firstWindow, delivery.lastWindow, section.today, zone),
                                formatKb(delivery.bytes),
                            ),
                        style = ThelpyTheme.typography.bodySmall,
                        color = ThelpyTheme.colors.textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ClockSection(
    clock: DebugClockSection,
    onEvent: (DebugMenuEvent) -> Unit,
) {
    Section(title = stringResource(R.string.debug_menu_clock)) {
        Text(
            text = clock.now.format(CLOCK_FORMAT),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
        )
        val source = if (clock.overridden) R.string.debug_menu_clock_overridden else R.string.debug_menu_clock_system
        Caption(stringResource(source))
        Options {
            ClockButton(R.string.debug_menu_clock_minus_day) { onEvent(DebugMenuEvent.ShiftClock(Duration.ofDays(-1))) }
            ClockButton(R.string.debug_menu_clock_plus_hour) { onEvent(DebugMenuEvent.ShiftClock(Duration.ofHours(1))) }
            ClockButton(R.string.debug_menu_clock_plus_day) { onEvent(DebugMenuEvent.ShiftClock(Duration.ofDays(1))) }
            ClockButton(R.string.debug_menu_clock_session_day) { onEvent(DebugMenuEvent.ClockToSessionDay) }
            if (clock.overridden) {
                ClockButton(R.string.debug_menu_clock_reset) { onEvent(DebugMenuEvent.ResetClock) }
            }
        }
    }
}

@Composable
private fun ClockButton(
    text: Int,
    onClick: () -> Unit,
) {
    ThelpyButton(
        text = stringResource(text),
        onClick = onClick,
        variant = ThelpyButtonVariant.Tonal,
        size = ThelpyButtonSize.Small,
    )
}

@Composable
internal fun DataSection(
    busy: Boolean,
    onEvent: (DebugMenuEvent) -> Unit,
) {
    Section(title = stringResource(R.string.debug_menu_data)) {
        Caption(stringResource(R.string.debug_menu_data_caption))
        listOf(
            R.string.debug_menu_simulate_moment to DebugMenuEvent.SimulateMoment,
            R.string.debug_menu_seed to DebugMenuEvent.SeedSampleData,
            R.string.debug_menu_baseline to DebugMenuEvent.BaselineFromRecentData,
            R.string.debug_menu_clear to DebugMenuEvent.ClearData,
        ).forEach { (text, event) ->
            ThelpyButton(
                text = stringResource(text),
                onClick = { onEvent(event) },
                variant = ThelpyButtonVariant.Tonal,
                enabled = !busy,
                fullWidth = true,
            )
        }
    }
}

private fun ForcedError.labelRes(): Int =
    when (this) {
        ForcedError.NONE -> R.string.debug_menu_error_none
        ForcedError.HTTP_500 -> R.string.debug_menu_error_500
        ForcedError.OFFLINE -> R.string.debug_menu_error_offline
    }

private val CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEEE, d.MM.yyyy, HH:mm", Locale.forLanguageTag("pl-PL"))
