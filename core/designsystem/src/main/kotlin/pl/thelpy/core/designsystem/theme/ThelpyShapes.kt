package pl.thelpy.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/** Shapes of SPEC §3.3. Read them through `ThelpyTheme.shapes`. */
@Immutable
public data class ThelpyShapes(
    /** 8 dp: text fields, banners, snackbar, code cells. */
    val small: CornerBasedShape = RoundedCornerShape(8.dp),
    /** 16 dp: cards. */
    val medium: CornerBasedShape = RoundedCornerShape(16.dp),
    /** 24 dp on every corner. */
    val large: CornerBasedShape = RoundedCornerShape(24.dp),
    /** 24 dp top corners only: bottom sheets. */
    val bottomSheet: CornerBasedShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    /** Pill: buttons, chips, switches, nav pill. */
    val full: CornerBasedShape = CircleShape,
)

/**
 * Material 3 mapping: extraSmall/small = [ThelpyShapes.small] (text fields, snackbar), medium = cards, large and
 * extraLarge = [ThelpyShapes.large] (Material bottom sheets take the top corners of extraLarge → 24 dp).
 */
public fun ThelpyShapes.toMaterialShapes(): Shapes =
    Shapes(
        extraSmall = small,
        small = small,
        medium = medium,
        large = large,
        extraLarge = large,
    )
