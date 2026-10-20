package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.designsystem.theme.rememberReducedMotion

/** Visual weight of a [ThelpyButton] (SPEC §4 C01). */
public enum class ThelpyButtonVariant {
    /** Primary action; at most one per screen. */
    Filled,

    /** Secondary action on a primaryContainer pill. */
    Tonal,

    /** Low-emphasis action without a container. */
    Text,

    /** Outlined in `error`; only for "Usuń wszystkie moje dane" and its confirmation. */
    Destructive,
}

/** Height of a [ThelpyButton]: 56 dp or 40 dp (touch target stays 48 dp). */
public enum class ThelpyButtonSize {
    Regular,
    Small,
}

/**
 * Pill button of SPEC §4 C01. [loading] shows a progress indicator, ignores clicks and keeps the enabled colors;
 * height grows with the font scale (minimum 56/40 dp).
 */
@Composable
public fun ThelpyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ThelpyButtonVariant = ThelpyButtonVariant.Filled,
    size: ThelpyButtonSize = ThelpyButtonSize.Regular,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    fullWidth: Boolean = false,
) {
    val colors = ThelpyTheme.colors
    val spacing = ThelpyTheme.spacing
    val palette = variant.palette(colors)
    val loadingLabel = stringResource(R.string.ds_button_loading)
    val minHeight: Dp
    val horizontalPadding: Dp
    if (size == ThelpyButtonSize.Regular) {
        minHeight = ThelpyTheme.sizes.buttonHeight
        horizontalPadding = spacing.xl
    } else {
        minHeight = ThelpyTheme.sizes.buttonHeightSmall
        horizontalPadding = spacing.l
    }
    Button(
        onClick = onClick,
        modifier =
            modifier
                .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
                .heightIn(min = minHeight)
                .semantics { if (loading) stateDescription = loadingLabel },
        enabled = enabled && !loading,
        shape = ThelpyTheme.shapes.full,
        colors = palette.toButtonColors(colors, loading),
        border = palette.border?.let { BorderStroke(ThelpyTheme.sizes.border, if (enabled) it else colors.outline) },
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = spacing.s),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                LoadingIndicator(color = palette.content)
            } else if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ICON_SIZE))
            }
            Text(
                text = text,
                style =
                    if (size == ThelpyButtonSize.Regular) {
                        ThelpyTheme.typography.titleSmall
                    } else {
                        ThelpyTheme.typography.label
                    },
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Spinning indicator; a static arc when reduced motion is on (SPEC §3.3). */
@Composable
private fun LoadingIndicator(
    color: Color,
    modifier: Modifier = Modifier,
) {
    if (rememberReducedMotion()) {
        CircularProgressIndicator(
            progress = { STATIC_PROGRESS },
            modifier = modifier.size(ICON_SIZE),
            color = color,
            strokeWidth = PROGRESS_STROKE,
            trackColor = Color.Transparent,
        )
    } else {
        CircularProgressIndicator(modifier = modifier.size(ICON_SIZE), color = color, strokeWidth = PROGRESS_STROKE)
    }
}

private val ICON_SIZE = 20.dp
private val PROGRESS_STROKE = 2.dp
private const val STATIC_PROGRESS = 0.75f

private class ButtonPalette(
    val container: Color,
    val content: Color,
    val border: Color?,
)

private fun ThelpyButtonVariant.palette(colors: ThelpyColors): ButtonPalette =
    when (this) {
        ThelpyButtonVariant.Filled -> {
            ButtonPalette(colors.primary, colors.onPrimary, border = null)
        }

        ThelpyButtonVariant.Tonal -> {
            ButtonPalette(colors.primaryContainer, colors.onPrimaryContainer, border = null)
        }

        ThelpyButtonVariant.Text -> {
            ButtonPalette(Color.Transparent, colors.primary, border = null)
        }

        ThelpyButtonVariant.Destructive -> {
            ButtonPalette(Color.Transparent, colors.error, border = colors.error)
        }
    }

private fun ButtonPalette.toButtonColors(
    colors: ThelpyColors,
    loading: Boolean,
): ButtonColors {
    // A loading button is disabled for input but keeps its look; a disabled one uses muted tokens.
    val hasContainer = container != Color.Transparent
    val disabledContainer = if (hasContainer) colors.surfaceMuted else Color.Transparent
    return ButtonColors(
        containerColor = container,
        contentColor = content,
        disabledContainerColor = if (loading) container else disabledContainer,
        disabledContentColor = if (loading) content else colors.textSecondary,
    )
}

/** Every C01 variant × size and the icon/disabled/loading/full-width states. */
@Composable
internal fun ThelpyButtonShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ThelpyButtonVariant.entries.forEach { variant ->
            ShowcaseItem(variant.name) {
                Row(horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
                    ThelpyButton(text = "Dalej", onClick = {}, variant = variant)
                    ThelpyButton(text = "Dalej", onClick = {}, variant = variant, size = ThelpyButtonSize.Small)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
                    ThelpyButton(text = "Dalej", onClick = {}, variant = variant, enabled = false)
                    ThelpyButton(text = "Dalej", onClick = {}, variant = variant, loading = true)
                }
            }
        }
        ShowcaseItem("Icon, small") {
            ThelpyButton(
                text = "Oznacz moment",
                onClick = {},
                variant = ThelpyButtonVariant.Tonal,
                size = ThelpyButtonSize.Small,
                icon = ThelpyIcons.Moment,
            )
        }
        ShowcaseItem("Full width") {
            ThelpyButton(text = "Zaczynamy", onClick = {}, fullWidth = true)
            ThelpyButton(
                text = "Usuń wszystkie moje dane",
                onClick = {},
                variant = ThelpyButtonVariant.Destructive,
                fullWidth = true,
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyButtonPreview() {
    ThelpyTheme { ThelpyButtonShowcase() }
}
