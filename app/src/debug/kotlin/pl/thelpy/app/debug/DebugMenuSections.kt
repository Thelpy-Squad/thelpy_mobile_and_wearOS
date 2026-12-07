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
import pl.thelpy.app.debug.catalog.CatalogRow
import pl.thelpy.app.debug.model.PersonalOffset
import pl.thelpy.app.debug.model.PersonalStatus
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.designsystem.component.EmotionChip
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonSize
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ToggleRow
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.ModelVerdict
import java.time.Duration
import java.time.LocalDate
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

/**
 * "Model" (arousal test): the seven switches that decide when a model notification comes (the filters decide which
 * verdicts are signals, the last three whether a MODEL prompt respects the daily limit and the 30-min gap and uses the
 * per-person offset), then the offset's status, today's counts through every filter stage, the newest verdict and the
 * last raw signals. The counts ignore the switches and always show every stage; they score on-wrist steps only (spec
 * §2.7). The times are in [zone] (Europe/Warsaw).
 */
@Composable
internal fun ModelSection(
    section: DebugModelSection,
    onEvent: (DebugMenuEvent) -> Unit,
    onOpenDayChart: () -> Unit,
    zone: ZoneId = WARSAW_ZONE,
) {
    val switches = section.switches
    Section(title = stringResource(R.string.debug_menu_model)) {
        Caption(stringResource(R.string.debug_menu_model_caption))
        CatalogRow(
            title = stringResource(R.string.debug_day_chart_entry_title),
            caption = stringResource(R.string.debug_day_chart_entry_caption),
            onClick = onOpenDayChart,
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_notifications),
            checked = switches.notifications,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.NOTIFICATIONS, it)) },
            description = stringResource(R.string.debug_menu_model_notifications_caption),
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_mute),
            checked = switches.mute,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.MUTE, it)) },
            description = stringResource(R.string.debug_menu_model_mute_caption),
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_persistence),
            checked = switches.persistence,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.PERSISTENCE, it)) },
            description = stringResource(R.string.debug_menu_model_persistence_caption),
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_cooldown),
            checked = switches.cooldown,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.COOLDOWN, it)) },
            description = stringResource(R.string.debug_menu_model_cooldown_caption),
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_daily_limit),
            checked = switches.dailyLimit,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.DAILY_LIMIT, it)) },
            description = stringResource(R.string.debug_menu_model_daily_limit_caption),
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_survey_gap),
            checked = switches.surveyGap,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.SURVEY_GAP, it)) },
            description = stringResource(R.string.debug_menu_model_survey_gap_caption),
        )
        ToggleRow(
            title = stringResource(R.string.debug_menu_model_personal),
            checked = switches.personal,
            onCheckedChange = { onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.PERSONAL, it)) },
            description = stringResource(R.string.debug_menu_model_personal_caption),
        )
        section.personal?.let { PersonalLine(it, section.today, zone) }
        ModelCounts(section, zone)
    }
}

/** The per-person offset's status, whatever its switch: the labelled surveys, then the fit or when it will be ready. */
@Composable
private fun PersonalLine(
    personal: PersonalStatus,
    today: LocalDate,
    zone: ZoneId,
) {
    val labelled = personal.labelled
    val needed = PersonalOffset.N_SURVEYS
    ModelLine(
        when (personal) {
            is PersonalStatus.Collecting -> {
                stringResource(R.string.debug_menu_model_personal_collecting, labelled, needed)
            }

            is PersonalStatus.Pending -> {
                val readyAt = formatArrival(personal.readyAt, today, zone, "HH:mm")
                stringResource(R.string.debug_menu_model_personal_pending, labelled, needed, readyAt)
            }

            is PersonalStatus.Fitted -> {
                val fitTime = formatArrival(personal.fitTime, today, zone, "HH:mm")
                val offset = signedOffset(personal.offset)
                stringResource(R.string.debug_menu_model_personal_fitted, personal.used, offset, fitTime)
            }
        },
    )
}

/** Today's counts, the newest verdict and the raw signals; loading is one caption line, as in the watch files. */
@Composable
private fun ModelCounts(
    section: DebugModelSection,
    zone: ZoneId,
) {
    val stats = section.stats
    when {
        stats == null -> {
            Caption(stringResource(R.string.debug_menu_model_loading))
        }

        stats.verdictsToday == 0 -> {
            Caption(stringResource(R.string.debug_menu_model_empty))
            LatestVerdict(section.latest, section.today, zone)
        }

        else -> {
            ModelStageLines(stats)
            LatestVerdict(section.latest, section.today, zone)
            SignalList(stats.recentSignals, section.today, zone)
        }
    }
}

@Composable
private fun ModelStageLines(stats: ModelDayStats) {
    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = pluralStringResource(R.plurals.debug_menu_model_today, stats.verdictsToday, stats.verdictsToday),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
        )
        ModelLine(
            stringResource(
                R.string.debug_menu_model_scored,
                stats.scoredSteps,
                decimal(stats.scoredHours, HOURS_DIGITS),
            ),
        )
        ModelLine(
            stringResource(
                R.string.debug_menu_model_off_wrist,
                stats.offWristSteps,
                decimal(stats.offWristHours, HOURS_DIGITS),
            ),
        )
        ModelLine(stringResource(R.string.debug_menu_model_fired, stats.firedSteps.count, rate(stats.firedSteps)))
        ModelLine(stringResource(R.string.debug_menu_model_raw, stats.raw.count, rate(stats.raw)))
        ModelLine(
            stringResource(
                R.string.debug_menu_model_after_persistence,
                stats.persistence.count,
                rate(stats.persistence),
            ),
        )
        ModelLine(
            stringResource(
                R.string.debug_menu_model_after_mute,
                stats.mutePersistence.count,
                rate(stats.mutePersistence),
            ),
        )
        ModelLine(
            stringResource(
                R.string.debug_menu_model_after_cooldown,
                stats.mutePersistenceCooldown.count,
                rate(stats.mutePersistenceCooldown),
            ),
        )
    }
}

/** The newest verdict of any day, labelled when it is off the wrist or the watch was not worn. */
@Composable
private fun LatestVerdict(
    latest: ModelVerdict?,
    today: LocalDate,
    zone: ZoneId,
) {
    if (latest == null) {
        ModelLine(stringResource(R.string.debug_menu_model_none))
    } else {
        val time = formatArrival(latest.t, today, zone, "HH:mm:ss")
        val probability = latest.probability?.let { decimal(it, PROBABILITY_DIGITS) }
        ModelLine(
            when {
                !latest.onWrist && probability == null -> {
                    stringResource(R.string.debug_menu_model_last_off_wrist_no_p, time)
                }

                !latest.onWrist -> {
                    stringResource(R.string.debug_menu_model_last_off_wrist, time, probability.orEmpty())
                }

                probability == null -> {
                    stringResource(R.string.debug_menu_model_last_not_worn, time)
                }

                else -> {
                    stringResource(R.string.debug_menu_model_last, time, probability)
                }
            },
        )
    }
}

/** The last raw signals of today, newest first; each row says which later stages kept it. */
@Composable
private fun SignalList(
    signals: List<ModelSignal>,
    today: LocalDate,
    zone: ZoneId,
) {
    Caption(stringResource(R.string.debug_menu_model_signals))
    if (signals.isEmpty()) Caption(stringResource(R.string.debug_menu_model_signals_empty))
    signals.forEach { signal ->
        val probability = signal.probability?.let { decimal(it, PROBABILITY_DIGITS) }
        Text(
            text =
                stringResource(
                    R.string.debug_menu_model_signal,
                    formatArrival(signal.t, today, zone, "HH:mm:ss"),
                    probability ?: stringResource(R.string.debug_menu_model_no_rate),
                    yesNo(signal.persistence),
                    yesNo(signal.mutePersistence),
                    yesNo(signal.mutePersistenceCooldown),
                ),
            style = ThelpyTheme.typography.bodySmall,
            color = ThelpyTheme.colors.textPrimary,
        )
    }
}

@Composable
private fun ModelLine(text: String) {
    Text(text = text, style = ThelpyTheme.typography.bodySmall, color = ThelpyTheme.colors.textPrimary)
}

/** A stage's count with its rate per scored hour, or a dash without scored steps. */
@Composable
private fun rate(count: ModelStageCount): String =
    count.perHour?.let { stringResource(R.string.debug_menu_model_per_hour, decimal(it, HOURS_DIGITS)) }
        ?: stringResource(R.string.debug_menu_model_no_rate)

@Composable
private fun yesNo(value: Boolean): String =
    stringResource(if (value) R.string.debug_menu_model_yes else R.string.debug_menu_model_no)

/** A number with a Polish decimal comma and [digits] decimals: "0,53", "2,0". */
private fun decimal(
    value: Double,
    digits: Int,
): String = String.format(MODEL_LOCALE, "%.${digits}f", value)

/** The offset with an explicit sign and three decimals: "+0,184"; a negative one keeps the sign of [decimal]. */
private fun signedOffset(offset: Double): String =
    if (offset >= 0) "+${decimal(offset, OFFSET_DIGITS)}" else decimal(offset, OFFSET_DIGITS)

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

private val MODEL_LOCALE: Locale = Locale.forLanguageTag("pl-PL")
private const val PROBABILITY_DIGITS = 2
private const val HOURS_DIGITS = 1
private const val OFFSET_DIGITS = 3
