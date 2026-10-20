package pl.thelpy.core.designsystem.theme

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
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
 * "Tokens" sheet (T-011): every color token with its hex value and the type scale. Developer reference for previews,
 * screenshots and the design system catalog (T-017); takes tokens explicitly because `ThelpyTheme` arrives in T-012.
 */
@Composable
internal fun TokensSheet(
    modifier: Modifier = Modifier,
    colors: ThelpyColors = thelpyColors(isSystemInDarkTheme()),
    typography: ThelpyTypography = DefaultThelpyTypography,
) {
    Column(
        modifier =
            modifier
                .background(colors.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(text = "Tokens", style = typography.headline, color = colors.textPrimary)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            colors.namedTokens().chunked(2).forEach { rowTokens ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowTokens.forEach { (name, color) ->
                        ColorSwatch(
                            name = name,
                            color = color,
                            colors = colors,
                            typography = typography,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            typography.namedStyles().forEach { (name, style) ->
                Column {
                    Text(text = name, style = typography.caption, color = colors.textSecondary)
                    Text(text = SAMPLE_TEXT, style = style, color = colors.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(
    name: String,
    color: Color,
    colors: ThelpyColors,
    typography: ThelpyTypography,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(8.dp)
        Box(
            modifier =
                Modifier
                    .size(40.dp)
                    .background(color, shape)
                    .border(1.dp, colors.outline, shape),
        )
        Column {
            Text(text = name, style = typography.label, color = colors.textPrimary)
            Text(text = color.hex(), style = typography.caption, color = colors.textSecondary)
        }
    }
}

@Preview(name = "Tokens light", widthDp = 412, heightDp = 1200)
@Preview(name = "Tokens dark", widthDp = 412, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Tokens font 2x", widthDp = 412, heightDp = 1200, fontScale = 2f)
@Composable
private fun TokensSheetPreview() {
    TokensSheet()
}
