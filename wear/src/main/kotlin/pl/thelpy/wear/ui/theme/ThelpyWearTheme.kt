package pl.thelpy.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

/**
 * Wear Material 3 theme of the watch app with the phone's dark tokens ([WearTokens], W-008/W-011): calm greens for
 * primary, the toggle and the tonal buttons; secondary and tertiary map to the phone's muted green, so no Wear default
 * accent (peach, red) shows up. The error slots keep the Wear defaults and are not used by the watch UI: the watch
 * shows no stress information and no alarms.
 */
@Composable
internal fun ThelpyWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ThelpyWearColors, content = content)
}

private val ThelpyWearColors: ColorScheme =
    ColorScheme(
        primary = Color(WearTokens.PRIMARY),
        primaryDim = Color(WearTokens.PRIMARY),
        primaryContainer = Color(WearTokens.PRIMARY_CONTAINER),
        onPrimary = Color(WearTokens.ON_PRIMARY),
        onPrimaryContainer = Color(WearTokens.ON_PRIMARY_CONTAINER),
        secondary = Color(WearTokens.SECONDARY),
        secondaryDim = Color(WearTokens.SECONDARY),
        secondaryContainer = Color(WearTokens.PRIMARY_CONTAINER),
        onSecondary = Color(WearTokens.ON_PRIMARY),
        onSecondaryContainer = Color(WearTokens.ON_PRIMARY_CONTAINER),
        tertiary = Color(WearTokens.SECONDARY),
        tertiaryDim = Color(WearTokens.SECONDARY),
        tertiaryContainer = Color(WearTokens.PRIMARY_CONTAINER),
        onTertiary = Color(WearTokens.ON_PRIMARY),
        onTertiaryContainer = Color(WearTokens.ON_PRIMARY_CONTAINER),
        surfaceContainerLow = Color(WearTokens.SURFACE),
        surfaceContainer = Color(WearTokens.SURFACE_MUTED),
        surfaceContainerHigh = Color(WearTokens.OUTLINE),
        onSurface = Color(WearTokens.TEXT_PRIMARY),
        onSurfaceVariant = Color(WearTokens.TEXT_SECONDARY),
        outline = Color(WearTokens.OUTLINE_STRONG),
        outlineVariant = Color(WearTokens.OUTLINE),
        background = Color(WearTokens.BACKGROUND),
        onBackground = Color(WearTokens.TEXT_PRIMARY),
    )
