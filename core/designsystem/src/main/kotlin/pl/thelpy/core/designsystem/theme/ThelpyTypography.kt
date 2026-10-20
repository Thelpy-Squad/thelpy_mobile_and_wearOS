package pl.thelpy.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import pl.thelpy.core.designsystem.R

// Font(resId, variationSettings) is still @ExperimentalTextApi in this Compose version; SPEC §3 mandates it.
@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: Int): Font =
    Font(
        resId = R.font.figtree,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

/** Figtree (OFL, `assets/licenses/OFL.txt`), weights 400/500/600 from the single variable font (SPEC §3). */
public val FigtreeFontFamily: FontFamily = FontFamily(figtree(400), figtree(500), figtree(600))

/** Text styles of SPEC §3.2. Body text never goes below 16 sp ([body]). */
@Immutable
public data class ThelpyTypography(
    /** 32/40 sp, 600, −0.01 em. Material `displaySmall`. */
    val display: TextStyle,
    /** 24/32 sp, 600. Material `headlineSmall`. */
    val headline: TextStyle,
    /** 20/28 sp, 600. Material `titleLarge`. */
    val title: TextStyle,
    /** 16/24 sp, 600. Material `titleMedium`. */
    val titleSmall: TextStyle,
    /** 16/24 sp, 400. Material `bodyLarge`. */
    val body: TextStyle,
    /** 14/20 sp, 400. Material `bodyMedium`. */
    val bodySmall: TextStyle,
    /** 14/20 sp, 500. Material `labelLarge`. */
    val label: TextStyle,
    /** 12/16 sp, 500. Material `labelMedium` and `bodySmall`. */
    val caption: TextStyle,
)

private fun style(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
    fontFamily: FontFamily,
) = TextStyle(
    fontFamily = fontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = 0.sp,
)

/** Builds the SPEC §3.2 scale on [fontFamily] (tests or fallbacks may pass another family). */
@Suppress("MagicNumber") // Literal SPEC §3.2 table (size / line height in sp).
public fun thelpyTypography(fontFamily: FontFamily = FigtreeFontFamily): ThelpyTypography =
    ThelpyTypography(
        display = style(32, 40, FontWeight.SemiBold, fontFamily).copy(letterSpacing = (-0.01).em),
        headline = style(24, 32, FontWeight.SemiBold, fontFamily),
        title = style(20, 28, FontWeight.SemiBold, fontFamily),
        titleSmall = style(16, 24, FontWeight.SemiBold, fontFamily),
        body = style(16, 24, FontWeight.Normal, fontFamily),
        bodySmall = style(14, 20, FontWeight.Normal, fontFamily),
        label = style(14, 20, FontWeight.Medium, fontFamily),
        caption = style(12, 16, FontWeight.Medium, fontFamily),
    )

/** Default Thelpy type scale on Figtree. */
public val DefaultThelpyTypography: ThelpyTypography = thelpyTypography()

/** Provides the active [ThelpyTypography]; `ThelpyTheme` (T-012) sets it. */
public val LocalThelpyTypography: ProvidableCompositionLocal<ThelpyTypography> =
    staticCompositionLocalOf { DefaultThelpyTypography }

/**
 * Material 3 mapping of SPEC §3.2. Slots the SPEC does not name keep Material sizes but use the same font family,
 * so every Material component renders in Figtree.
 */
public fun ThelpyTypography.toMaterialTypography(): Typography {
    val family = body.fontFamily
    val base = Typography()
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = display,
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = headline,
        titleLarge = title,
        titleMedium = titleSmall,
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = body,
        bodyMedium = bodySmall,
        bodySmall = caption,
        labelLarge = label,
        labelMedium = caption,
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
}
