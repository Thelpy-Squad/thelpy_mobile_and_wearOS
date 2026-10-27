package pl.thelpy.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Full color token set of SPEC §3.1. Read it in composables through [LocalThelpyColors]
 * (later `ThelpyTheme.colors`, T-012); Material components get the subset mapped by [toColorScheme].
 *
 * Stress/tension data uses only the `tension*` tokens and [accent], never [error] (CLAUDE.md).
 */
@Immutable
public data class ThelpyColors(
    /** Screen background. */
    val background: Color,
    /** Cards, sheets, bottom bar. */
    val surface: Color,
    /** Text fields, section backgrounds, code cells. */
    val surfaceMuted: Color,
    /** Main button (one per screen), selection, active switch. */
    val primary: Color,
    /** Content on [primary]. */
    val onPrimary: Color,
    /** Selected chips, active tab pill, tonal button, privacy banner. */
    val primaryContainer: Color,
    /** Content on [primaryContainer]. */
    val onPrimaryContainer: Color,
    /** Decoration only (illustrations). */
    val secondary: Color,
    /** Moment dot/marker, illustration detail; never text. */
    val accent: Color,
    /** Main text. */
    val textPrimary: Color,
    /** Secondary text, inactive tabs. */
    val textSecondary: Color,
    /** Card borders, dividers (decorative). */
    val outline: Color,
    /** Control borders (chip, checkbox, switch, code cell), step dots. */
    val outlineStrong: Color,
    /** Form validation ONLY. */
    val error: Color,
    /** Tension scale low. */
    val tensionCalm: Color,
    /** Tension scale mid. */
    val tensionNeutral: Color,
    /** Tension scale high (warm sand, not red). */
    val tensionHigh: Color,
    /** Unselected pleasant feeling chip (light green tint, D-095). */
    val feelingPleasant: Color,
    /** Unselected difficult feeling chip (light sand tint, never red, D-095). */
    val feelingDifficult: Color,
    /** Selected difficult feeling chip, content [textPrimary] (selected pleasant uses [primaryContainer]). */
    val feelingDifficultSelected: Color,
    /** Behind sheets/dialogs (alpha included). */
    val scrim: Color,
    /** Snackbar background (= [textPrimary]). */
    val inverseSurface: Color,
    /** Snackbar text (= [background]). */
    val onInverseSurface: Color,
    /** True for the dark token set. */
    val isDark: Boolean,
)

/** Light token set (SPEC §3.1, "Light" column). */
public val LightThelpyColors: ThelpyColors =
    ThelpyColors(
        background = Color(0xFFF7F4EE),
        surface = Color(0xFFFFFDF9),
        surfaceMuted = Color(0xFFEFE8DC),
        primary = Color(0xFF2F5D4A),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDCE7DC),
        onPrimaryContainer = Color(0xFF1B3A2D),
        secondary = Color(0xFFA8BFA9),
        accent = Color(0xFFB06A4C),
        textPrimary = Color(0xFF1F2A24),
        textSecondary = Color(0xFF5E6B63),
        outline = Color(0xFFDDD5C7),
        outlineStrong = Color(0xFF78837B),
        error = Color(0xFF9E4A36),
        tensionCalm = Color(0xFFA8BFA9),
        tensionNeutral = Color(0xFFE6DCCB),
        tensionHigh = Color(0xFFD9A77E),
        feelingPleasant = Color(0xFFEEF4EB),
        feelingDifficult = Color(0xFFF8ECE0),
        feelingDifficultSelected = Color(0xFFEBC9A8),
        scrim = Color(0x52161A18),
        inverseSurface = Color(0xFF1F2A24),
        onInverseSurface = Color(0xFFF7F4EE),
        isDark = false,
    )

/** Dark token set (SPEC §3.1, "Dark" column). */
public val DarkThelpyColors: ThelpyColors =
    ThelpyColors(
        background = Color(0xFF161A18),
        surface = Color(0xFF1F2421),
        surfaceMuted = Color(0xFF282E2A),
        primary = Color(0xFF8FC1A8),
        onPrimary = Color(0xFF0F241A),
        primaryContainer = Color(0xFF2C4537),
        onPrimaryContainer = Color(0xFFCFE6D8),
        secondary = Color(0xFF7E9A82),
        accent = Color(0xFFE0A084),
        textPrimary = Color(0xFFECEAE4),
        textSecondary = Color(0xFFA9B2AC),
        outline = Color(0xFF39403B),
        outlineStrong = Color(0xFF7D877F),
        error = Color(0xFFE8A08C),
        tensionCalm = Color(0xFF5E7D66),
        tensionNeutral = Color(0xFF4A463E),
        tensionHigh = Color(0xFF8A5C3C),
        feelingPleasant = Color(0xFF222E26),
        feelingDifficult = Color(0xFF30271F),
        feelingDifficultSelected = Color(0xFF5A3E2B),
        scrim = Color(0x8F000000),
        inverseSurface = Color(0xFFECEAE4),
        onInverseSurface = Color(0xFF161A18),
        isDark = true,
    )

/** Token set for the given theme. */
public fun thelpyColors(darkTheme: Boolean): ThelpyColors = if (darkTheme) DarkThelpyColors else LightThelpyColors

/** Provides the active [ThelpyColors]; `ThelpyTheme` (T-012) sets it. Defaults to the light set. */
public val LocalThelpyColors: ProvidableCompositionLocal<ThelpyColors> =
    staticCompositionLocalOf { LightThelpyColors }

/**
 * Material 3 mapping of SPEC §3.1. Slots the SPEC does not name are filled from Thelpy tokens too (DECISIONS.md,
 * T-011) so no Material baseline (purple) color can leak into components: secondary/tertiary containers =
 * primaryContainer (FilterChip selection, NavigationBar indicator), surface containers = surface (sheets, menus) and
 * surfaceMuted (filled text fields), no tonal elevation tint.
 */
public fun ThelpyColors.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = primary,
        secondary = secondary,
        onSecondary = textPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        tertiary = secondary,
        onTertiary = textPrimary,
        tertiaryContainer = primaryContainer,
        onTertiaryContainer = onPrimaryContainer,
        background = background,
        onBackground = textPrimary,
        surface = surface,
        onSurface = textPrimary,
        surfaceVariant = surfaceMuted,
        onSurfaceVariant = textSecondary,
        surfaceTint = surface,
        inverseSurface = inverseSurface,
        inverseOnSurface = onInverseSurface,
        error = error,
        onError = onPrimary,
        errorContainer = surfaceMuted,
        onErrorContainer = error,
        outline = outlineStrong,
        outlineVariant = outline,
        scrim = scrim,
        surfaceBright = surface,
        surfaceDim = background,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceMuted,
    )
}
