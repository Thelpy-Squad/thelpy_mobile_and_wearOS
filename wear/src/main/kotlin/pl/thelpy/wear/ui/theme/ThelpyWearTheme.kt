package pl.thelpy.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

/**
 * Wear Material 3 theme of the watch app with the phone's accent tokens ([WearTokens], W-008); W-011 may extend the
 * mapping for the status screens.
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
        surfaceContainerLow = Color(WearTokens.SURFACE),
        surfaceContainer = Color(WearTokens.SURFACE_MUTED),
        onSurface = Color(WearTokens.TEXT_PRIMARY),
        onSurfaceVariant = Color(WearTokens.TEXT_SECONDARY),
        outlineVariant = Color(WearTokens.OUTLINE),
        background = Color(WearTokens.BACKGROUND),
        onBackground = Color(WearTokens.TEXT_PRIMARY),
    )
