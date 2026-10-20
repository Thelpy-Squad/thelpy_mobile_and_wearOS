package pl.thelpy.core.designsystem.theme

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

/** Pangram with every Polish diacritic, to check Figtree glyph coverage. Developer-only sheet, not patient UI. */
private const val SAMPLE_TEXT = "Zażółć gęślą jaźń"

internal fun ThelpyColors.namedTokens(): List<Pair<String, Color>> =
    listOf(
        "background" to background,
        "surface" to surface,
        "surfaceMuted" to surfaceMuted,
        "primary" to primary,
        "onPrimary" to onPrimary,
        "primaryContainer" to primaryContainer,
        "onPrimaryContainer" to onPrimaryContainer,
        "secondary" to secondary,
        "accent" to accent,
        "textPrimary" to textPrimary,
        "textSecondary" to textSecondary,
        "outline" to outline,
        "outlineStrong" to outlineStrong,
        "error" to error,
        "tensionCalm" to tensionCalm,
        "tensionNeutral" to tensionNeutral,
        "tensionHigh" to tensionHigh,
        "scrim" to scrim,
        "inverseSurface" to inverseSurface,
        "onInverseSurface" to onInverseSurface,
    )

private fun ThelpyTypography.namedStyles(): List<Pair<String, TextStyle>> =
    listOf(
        "display" to display,
        "headline" to headline,
        "title" to title,
        "titleSmall" to titleSmall,
        "body" to body,
        "bodySmall" to bodySmall,
        "label" to label,
        "caption" to caption,
    )

internal fun Color.hex(): String = String.format(Locale.ROOT, "#%08X", toArgb())

/**
 * "Tokens" sheet (T-011/T-012): every color token with its hex value, the type scale, spacing and shapes of the
 * current [ThelpyTheme]. Developer reference for previews, screenshots and the design system catalog (T-017).
 */
@Composable
internal fun TokensSheet(modifier: Modifier = Modifier) {
    val colors = ThelpyTheme.colors
    val typography = ThelpyTheme.typography
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            modifier
                .background(colors.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
    ) {
        Text(text = "Tokens", style = typography.headline, color = colors.textPrimary)
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            colors.namedTokens().chunked(2).forEach { rowTokens ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.m)) {
                    rowTokens.forEach { (name, color) ->
                        ColorSwatch(name = name, color = color, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            typography.namedStyles().forEach { (name, style) ->
                Column {
                    Text(text = name, style = typography.caption, color = colors.textSecondary)
                    Text(text = SAMPLE_TEXT, style = style, color = colors.textPrimary)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            spacing.namedSteps().forEach { (name, value) ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$name ${value.value.toInt()}",
                        style = typography.caption,
                        color = colors.textSecondary,
                        modifier = Modifier.width(SPACING_LABEL_WIDTH),
                    )
                    Box(Modifier.size(width = value, height = spacing.l).background(colors.primary))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.m)) {
            ThelpyTheme.shapes.namedShapes().forEach { (name, shape) ->
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(ThelpyTheme.sizes.buttonHeight)
                                .background(colors.primaryContainer, shape)
                                .border(ThelpyTheme.sizes.border, colors.outlineStrong, shape),
                    )
                    Text(text = name, style = typography.caption, color = colors.textSecondary)
                }
            }
        }
    }
}

private fun ThelpySpacing.namedSteps(): List<Pair<String, Dp>> =
    listOf(
        "xs" to xs,
        "s" to s,
        "m" to m,
        "l" to l,
        "screen" to screen,
        "xl" to xl,
        "xxl" to xxl,
        "xxxl" to xxxl,
    )

private fun ThelpyShapes.namedShapes(): List<Pair<String, Shape>> =
    listOf("small" to small, "medium" to medium, "large" to large, "sheet" to bottomSheet, "full" to full)

private val SPACING_LABEL_WIDTH = 72.dp

@Composable
private fun ColorSwatch(
    name: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val typography = ThelpyTheme.typography
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = ThelpyTheme.shapes.small
        Box(
            modifier =
                Modifier
                    .size(ThelpyTheme.sizes.chipHeight)
                    .background(color, shape)
                    .border(ThelpyTheme.sizes.border, colors.outline, shape),
        )
        Column {
            Text(text = name, style = typography.label, color = colors.textPrimary)
            Text(text = color.hex(), style = typography.caption, color = colors.textSecondary)
        }
    }
}

@Preview(name = "Tokens light", widthDp = 412, heightDp = 1600)
@Preview(name = "Tokens dark", widthDp = 412, heightDp = 1600, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Tokens font 2x", widthDp = 412, heightDp = 1600, fontScale = 2f)
@Composable
private fun TokensSheetPreview() {
    ThelpyTheme { TokensSheet() }
}
