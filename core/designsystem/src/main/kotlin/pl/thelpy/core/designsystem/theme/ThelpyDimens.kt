package pl.thelpy.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing scale of SPEC §3.3 (dp). Read it through `ThelpyTheme.spacing`; layout roles map to the scale as
 * [screenHorizontal], [cardGap], [cardPadding] and [section].
 */
@Immutable
public data class ThelpySpacing(
    val xs: Dp = 4.dp,
    val s: Dp = 8.dp,
    val m: Dp = 12.dp,
    val l: Dp = 16.dp,
    val screen: Dp = 20.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 48.dp,
) {
    /** Screen horizontal margin (20 dp). */
    val screenHorizontal: Dp get() = screen

    /** Gap between cards (12 dp). */
    val cardGap: Dp get() = m

    /** Padding inside a card (16 dp). */
    val cardPadding: Dp get() = l

    /** Gap between sections (24 dp). */
    val section: Dp get() = xl
}

/** Component sizes of SPEC §3.3. Read them through `ThelpyTheme.sizes`. */
@Immutable
public data class ThelpySizes(
    /** Minimum touch target of every interactive element. */
    val minTouchTarget: Dp = 48.dp,
    /** Primary (regular) button height. */
    val buttonHeight: Dp = 56.dp,
    /** Small button height. */
    val buttonHeightSmall: Dp = 40.dp,
    /** Chip height. */
    val chipHeight: Dp = 40.dp,
    /** Border width; hierarchy comes from surface color + this border, never from elevation or shadows. */
    val border: Dp = 1.dp,
)
