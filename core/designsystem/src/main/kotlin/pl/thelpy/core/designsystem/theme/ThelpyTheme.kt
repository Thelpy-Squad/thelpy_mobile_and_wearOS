package pl.thelpy.core.designsystem.theme

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

/** Default spacing scale (SPEC §3.3). */
public val DefaultThelpySpacing: ThelpySpacing = ThelpySpacing()

/** Default shapes (SPEC §3.3). */
public val DefaultThelpyShapes: ThelpyShapes = ThelpyShapes()

/** Default component sizes (SPEC §3.3). */
public val DefaultThelpySizes: ThelpySizes = ThelpySizes()

/**
 * Thelpy theme: provides [ThelpyColors] and [ThelpyTypography] and configures [MaterialTheme] with their mapping
 * (plus [ThelpyShapes]) so Material components render with Thelpy tokens. Dark theme follows the system setting.
 */
@Composable
public fun ThelpyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = thelpyColors(darkTheme)
    val typography = DefaultThelpyTypography
    CompositionLocalProvider(
        LocalThelpyColors provides colors,
        LocalThelpyTypography provides typography,
    ) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(),
            typography = typography.toMaterialTypography(),
            shapes = DefaultThelpyShapes.toMaterialShapes(),
            content = content,
        )
    }
}

/** Access point for every design token: `ThelpyTheme.colors`, `.typography`, `.spacing`, `.shapes`, `.sizes`. */
public object ThelpyTheme {
    /** Colors of the current theme (light/dark). */
    public val colors: ThelpyColors
        @Composable
        @ReadOnlyComposable
        get() = LocalThelpyColors.current

    /** Type scale. */
    public val typography: ThelpyTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalThelpyTypography.current

    /** Spacing scale; identical in both themes. */
    public val spacing: ThelpySpacing get() = DefaultThelpySpacing

    /** Shapes; identical in both themes. */
    public val shapes: ThelpyShapes get() = DefaultThelpyShapes

    /** Component sizes; identical in both themes. */
    public val sizes: ThelpySizes get() = DefaultThelpySizes
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyThemePreview() {
    ThelpyTheme {
        Column(
            modifier =
                Modifier
                    .background(ThelpyTheme.colors.background)
                    .padding(ThelpyTheme.spacing.screen),
        ) {
            Column(
                modifier =
                    Modifier
                        .background(ThelpyTheme.colors.surface, ThelpyTheme.shapes.medium)
                        .border(ThelpyTheme.sizes.border, ThelpyTheme.colors.outline, ThelpyTheme.shapes.medium)
                        .padding(ThelpyTheme.spacing.cardPadding),
            ) {
                Text(text = "Thelpy", style = ThelpyTheme.typography.title, color = ThelpyTheme.colors.textPrimary)
                Text(text = "Zażółć gęślą jaźń", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
