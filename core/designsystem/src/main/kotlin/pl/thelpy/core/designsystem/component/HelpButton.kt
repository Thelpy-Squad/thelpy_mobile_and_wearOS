package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Crisis help entry of SPEC §4 C04: a calm primaryContainer pill with the Help icon and "Pomoc" — never red.
 * [compact] shows only the icon (content description "Pomoc") for places without room for the label.
 */
@Composable
public fun HelpButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val label = stringResource(R.string.ds_help_button)
    if (compact) {
        val colors = ThelpyTheme.colors
        FilledIconButton(
            onClick = onClick,
            modifier = modifier.size(ThelpyTheme.sizes.minTouchTarget),
            shape = ThelpyTheme.shapes.full,
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
        ) {
            Icon(imageVector = ThelpyIcons.Help, contentDescription = label)
        }
    } else {
        ThelpyButton(
            text = label,
            onClick = onClick,
            modifier = modifier,
            variant = ThelpyButtonVariant.Tonal,
            size = ThelpyButtonSize.Small,
            icon = ThelpyIcons.Help,
        )
    }
}

/** Both C04 forms. */
@Composable
internal fun HelpButtonShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("Default") { HelpButton(onClick = {}) }
        ShowcaseItem("Compact") { HelpButton(onClick = {}, compact = true) }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun HelpButtonPreview() {
    ThelpyTheme { HelpButtonShowcase() }
}
