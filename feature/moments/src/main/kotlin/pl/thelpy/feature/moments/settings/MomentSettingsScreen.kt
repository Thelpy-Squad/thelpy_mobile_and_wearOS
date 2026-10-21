package pl.thelpy.feature.moments.settings

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.component.ToggleRow
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.AppSettings
import pl.thelpy.feature.moments.R
import pl.thelpy.feature.moments.common.formatTime
import pl.thelpy.feature.moments.settings.MomentSettingsUiState.Content
import java.time.LocalTime

/** P19 destination. */
@Composable
internal fun MomentSettingsRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MomentSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MomentSettingsScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
    )
}

/**
 * P19 Ustawienia momentów (SPEC §5.2): how many times a day the watch may ask (0–5), "Tylko zapisuj, nie pytaj" and
 * the quiet hours. Moments are always saved; these settings only decide whether a notification asks. Stateless.
 */
@Composable
internal fun MomentSettingsScreen(
    state: MomentSettingsUiState,
    onEvent: (MomentSettingsEvent) -> Unit,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.moments_title_settings),
            onBack = onBack,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
        when (state) {
            MomentSettingsUiState.Loading -> {
                Box(modifier = Modifier.weight(1f))
            }

            is Content -> {
                MomentSettingsContent(state = state, onEvent = onEvent, modifier = Modifier.weight(1f))
                state.editing?.let { boundary ->
                    QuietHoursPicker(
                        initial =
                            if (boundary ==
                                QuietHoursBoundary.START
                            ) {
                                state.quietHoursStart
                            } else {
                                state.quietHoursEnd
                            },
                        title =
                            stringResource(
                                if (boundary == QuietHoursBoundary.START) {
                                    R.string.moments_settings_quiet_from_title
                                } else {
                                    R.string.moments_settings_quiet_to_title
                                },
                            ),
                        onEvent = onEvent,
                    )
                }
            }
        }
    }
}

@Composable
private fun MomentSettingsContent(
    state: Content,
    onEvent: (MomentSettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.m),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
    ) {
        Text(
            text = stringResource(R.string.moments_settings_intro),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textSecondary,
        )
        SettingsSection(
            title = stringResource(R.string.moments_settings_limit_title),
            description = stringResource(R.string.moments_settings_limit_body),
        ) {
            PromptLimitPicker(
                selected = state.dailyPromptLimit,
                onSelect = { onEvent(MomentSettingsEvent.PromptLimitSelected(it)) },
            )
        }
        ToggleRow(
            title = stringResource(R.string.moments_settings_only_record),
            description = stringResource(R.string.moments_settings_only_record_body),
            checked = state.onlyRecord,
            onCheckedChange = { onEvent(MomentSettingsEvent.OnlyRecordChanged(it)) },
        )
        SettingsSection(
            title = stringResource(R.string.moments_settings_quiet_title),
            description = stringResource(R.string.moments_settings_quiet_body),
        ) {
            TimeRow(
                label = stringResource(R.string.moments_settings_quiet_from),
                time = state.quietHoursStart,
                onClick = { onEvent(MomentSettingsEvent.EditQuietHours(QuietHoursBoundary.START)) },
            )
            TimeRow(
                label = stringResource(R.string.moments_settings_quiet_to),
                time = state.quietHoursEnd,
                onClick = { onEvent(MomentSettingsEvent.EditQuietHours(QuietHoursBoundary.END)) },
            )
        }
        if (state.customized) {
            ThelpyButton(
                text = stringResource(R.string.moments_settings_reset),
                onClick = { onEvent(MomentSettingsEvent.ResetToDefaults) },
                variant = ThelpyButtonVariant.Text,
                fullWidth = true,
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(text = description, style = ThelpyTheme.typography.bodySmall, color = ThelpyTheme.colors.textSecondary)
        content()
    }
}

@Composable
private fun PromptLimitPicker(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.moments_settings_limit_title)
    val options = AppSettings.PROMPT_LIMIT_RANGE.toList()
    // Six narrow segments leave no room for the check icon, so the chosen number is filled with `primary` (SPEC §3.1
    // "selection"): a clear light/dark difference to the other segments, not a hue-only cue on primaryContainer.
    val colors = ThelpyTheme.colors
    val segmentColors =
        SegmentedButtonDefaults.colors(
            activeContainerColor = colors.primary,
            activeContentColor = colors.onPrimary,
            activeBorderColor = colors.primary,
            inactiveContainerColor = colors.surface,
            inactiveContentColor = colors.textPrimary,
            inactiveBorderColor = colors.outlineStrong,
        )
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth().semantics { contentDescription = label }) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = segmentColors,
                icon = {},
                label = { Text(text = option.toString(), style = ThelpyTheme.typography.label) },
            )
        }
    }
}

@Composable
private fun TimeRow(
    label: String,
    time: LocalTime,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = ThelpyTheme.sizes.buttonHeight)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.l),
    ) {
        Text(
            text = label,
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(text = formatTime(time), style = ThelpyTheme.typography.titleSmall, color = ThelpyTheme.colors.primary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietHoursPicker(
    initial: LocalTime,
    title: String,
    onEvent: (MomentSettingsEvent) -> Unit,
) {
    val pickerState =
        rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = { onEvent(MomentSettingsEvent.TimePickerDismissed) },
        title = { Text(text = title) },
        text = { TimePicker(state = pickerState) },
        confirmButton = {
            ThelpyButton(
                text = stringResource(R.string.moments_settings_time_confirm),
                onClick = {
                    onEvent(MomentSettingsEvent.QuietHoursPicked(LocalTime.of(pickerState.hour, pickerState.minute)))
                },
                variant = ThelpyButtonVariant.Text,
            )
        },
        dismissButton = {
            ThelpyButton(
                text = stringResource(R.string.moments_settings_time_cancel),
                onClick = { onEvent(MomentSettingsEvent.TimePickerDismissed) },
                variant = ThelpyButtonVariant.Text,
            )
        },
        containerColor = ThelpyTheme.colors.surface,
    )
}

internal object MomentSettingsPreviewData {
    /** The therapist's defaults of the persona: 3 a day, quiet 22:00–07:00. */
    val default: Content =
        Content(
            dailyPromptLimit = 3,
            onlyRecord = false,
            quietHoursStart = LocalTime.of(22, 0),
            quietHoursEnd = LocalTime.of(7, 0),
            customized = false,
        )

    val customized: Content =
        default.copy(dailyPromptLimit = 1, onlyRecord = true, quietHoursStart = LocalTime.of(21, 30), customized = true)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentSettingsDefaultPreview() {
    ThelpyTheme {
        MomentSettingsScreen(
            state = MomentSettingsPreviewData.default,
            onEvent = {},
            onBack = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentSettingsCustomizedPreview() {
    ThelpyTheme {
        MomentSettingsScreen(
            state = MomentSettingsPreviewData.customized,
            onEvent = {},
            onBack = {},
            onOpenHelp = {},
            onOpenProfile = {},
        )
    }
}
