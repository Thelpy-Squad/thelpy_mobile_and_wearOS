package pl.thelpy.app.debug

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.coroutines.delay
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.Duration

/**
 * An action of the debug menu that waits for the tester's confirmation (field test: a misclick must not damage data).
 * [ShiftClock] and [SelectScenario] carry what the action needs; the texts are the `debug_menu_confirm_*` strings.
 */
internal sealed interface DebugConfirmation {
    @get:StringRes val title: Int

    @get:StringRes val text: Int

    @get:StringRes val confirm: Int

    /** Reads or writes the local data: waits while an earlier data action still runs. */
    val usesData: Boolean get() = false

    data object ClearData : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_clear_title
        override val text: Int get() = R.string.debug_menu_confirm_clear_text
        override val confirm: Int get() = R.string.debug_menu_confirm_clear_action
        override val usesData: Boolean get() = true
    }

    data object SimulateMoment : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_moment_title
        override val text: Int get() = R.string.debug_menu_confirm_moment_text
        override val confirm: Int get() = R.string.debug_menu_confirm_moment_action
        override val usesData: Boolean get() = true
    }

    data object SeedSampleData : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_seed_title
        override val text: Int get() = R.string.debug_menu_confirm_seed_text
        override val confirm: Int get() = R.string.debug_menu_confirm_seed_action
        override val usesData: Boolean get() = true
    }

    data object BaselineFromRecentData : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_baseline_title
        override val text: Int get() = R.string.debug_menu_confirm_baseline_text
        override val confirm: Int get() = R.string.debug_menu_confirm_baseline_action
        override val usesData: Boolean get() = true
    }

    data class ShiftClock(
        val by: Duration,
    ) : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_clock_title
        override val text: Int get() = R.string.debug_menu_confirm_clock_text
        override val confirm: Int get() = R.string.debug_menu_confirm_clock_action
    }

    data object ClockToSessionDay : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_clock_title
        override val text: Int get() = R.string.debug_menu_confirm_clock_text
        override val confirm: Int get() = R.string.debug_menu_confirm_clock_action
    }

    data class SelectScenario(
        val scenario: String,
    ) : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_scenario_title
        override val text: Int get() = R.string.debug_menu_confirm_scenario_text
        override val confirm: Int get() = R.string.debug_menu_confirm_scenario_action
    }

    data class SelectForcedError(
        val error: ForcedError,
    ) : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_error_title
        override val text: Int get() = R.string.debug_menu_confirm_error_text
        override val confirm: Int get() = R.string.debug_menu_confirm_error_action
    }

    data class PlaySensorScenario(
        val scenario: String,
    ) : DebugConfirmation {
        override val title: Int get() = R.string.debug_menu_confirm_play_title
        override val text: Int get() = R.string.debug_menu_confirm_play_text
        override val confirm: Int get() = R.string.debug_menu_confirm_play_action
    }
}

/**
 * The confirm button stays disabled this long after the dialog opens: the second tap of a fast double tap on a menu
 * button must not land on the confirm button.
 */
private const val CONFIRM_ARM_DELAY_MS = 500L

/**
 * Asks before a debug action runs. "Anuluj" is the emphasised button and gets the initial focus, so a stray Enter does
 * nothing. Not destructive-styled: stress and alarm colours are off limits, and the menu is a tool, not an alarm.
 */
@Composable
internal fun DebugConfirmationDialog(
    confirmation: DebugConfirmation,
    busy: Boolean,
    onEvent: (DebugMenuEvent) -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    var armed by remember(confirmation) { mutableStateOf(false) }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    LaunchedEffect(confirmation) {
        delay(CONFIRM_ARM_DELAY_MS)
        armed = true
    }
    AlertDialog(
        onDismissRequest = { onEvent(DebugMenuEvent.DismissPending) },
        title = {
            Text(
                text = stringResource(confirmation.title),
                modifier = Modifier.semantics { heading() },
            )
        },
        text = { Text(text = stringResource(confirmation.text)) },
        confirmButton = {
            ThelpyButton(
                text = stringResource(confirmation.confirm),
                onClick = { onEvent(DebugMenuEvent.ConfirmPending) },
                variant = ThelpyButtonVariant.Text,
                enabled = armed && !(busy && confirmation.usesData),
            )
        },
        dismissButton = {
            ThelpyButton(
                text = stringResource(R.string.debug_menu_confirm_cancel),
                onClick = { onEvent(DebugMenuEvent.DismissPending) },
                variant = ThelpyButtonVariant.Tonal,
                modifier = Modifier.focusRequester(cancelFocus),
            )
        },
        containerColor = ThelpyTheme.colors.surface,
    )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DebugConfirmationDialogPreview() {
    ThelpyTheme { DebugConfirmationDialog(confirmation = DebugConfirmation.ClearData, busy = false, onEvent = {}) }
}
