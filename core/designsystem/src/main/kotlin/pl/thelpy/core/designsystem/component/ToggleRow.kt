package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Setting row of SPEC §4 C19: [title], optional [description] and a switch; the whole row toggles (Switch role).
 * [locked] settings are chosen by the therapist: the switch is disabled and a lock icon with [lockedLabel]
 * ("Ustawia terapeuta") explains why.
 */
@Composable
public fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    locked: Boolean = false,
    lockedLabel: String = stringResource(R.string.ds_toggle_locked),
) {
    val colors = ThelpyTheme.colors
    val spacing = ThelpyTheme.spacing
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = ThelpyTheme.sizes.buttonHeight)
                .toggleable(value = checked, enabled = !locked, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(vertical = spacing.s),
        horizontalArrangement = Arrangement.spacedBy(spacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(text = title, style = ThelpyTheme.typography.body, color = colors.textPrimary)
            if (description != null) {
                Text(text = description, style = ThelpyTheme.typography.bodySmall, color = colors.textSecondary)
            }
            if (locked) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = ThelpyIcons.Privacy,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(LOCK_ICON_SIZE),
                    )
                    Text(text = lockedLabel, style = ThelpyTheme.typography.caption, color = colors.textSecondary)
                }
            }
        }
        // The row handles input and semantics; the switch only shows the state.
        Switch(checked = checked, onCheckedChange = null, enabled = !locked, colors = thelpySwitchColors())
    }
}

@Composable
private fun thelpySwitchColors(): SwitchColors {
    val colors = ThelpyTheme.colors
    return SwitchDefaults.colors(
        checkedThumbColor = colors.onPrimary,
        checkedTrackColor = colors.primary,
        checkedBorderColor = colors.primary,
        uncheckedThumbColor = colors.outlineStrong,
        uncheckedTrackColor = colors.surfaceMuted,
        uncheckedBorderColor = colors.outlineStrong,
        disabledCheckedThumbColor = colors.surface,
        disabledCheckedTrackColor = colors.outlineStrong,
        disabledCheckedBorderColor = colors.outlineStrong,
        disabledUncheckedThumbColor = colors.outline,
        disabledUncheckedTrackColor = colors.surfaceMuted,
        disabledUncheckedBorderColor = colors.outline,
    )
}

private val LOCK_ICON_SIZE = 16.dp

/** C19 states: off, on with description, locked on/off. */
@Composable
internal fun ToggleRowShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("Off") { ToggleRow(title = "Powiadomienia", checked = false, onCheckedChange = {}) }
        ShowcaseItem("On, description") {
            ToggleRow(
                title = "Dane z czujników",
                description = "Przetwarzane tylko na telefonie",
                checked = true,
                onCheckedChange = {},
            )
        }
        ShowcaseItem("Locked on") {
            ToggleRow(title = "Momenty", checked = true, onCheckedChange = {}, locked = true)
        }
        ShowcaseItem("Locked off") {
            ToggleRow(title = "Zadania domowe", checked = false, onCheckedChange = {}, locked = true)
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ToggleRowPreview() {
    ThelpyTheme { ToggleRowShowcase() }
}
