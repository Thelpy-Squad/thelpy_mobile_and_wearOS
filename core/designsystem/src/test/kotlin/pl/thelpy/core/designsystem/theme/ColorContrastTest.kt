package pl.thelpy.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** WCAG 2.x contrast of the SPEC §3.1 tokens (T-011 acceptance), both themes. */
class ColorContrastTest {
    private val themes = listOf("light" to LightThelpyColors, "dark" to DarkThelpyColors)

    @Test
    fun text_onBackgrounds_meetsAa() {
        themes.forEach { (theme, c) ->
            listOf("textPrimary" to c.textPrimary, "textSecondary" to c.textSecondary).forEach { (fg, fgColor) ->
                listOf(
                    "background" to c.background,
                    "surface" to c.surface,
                    "surfaceMuted" to c.surfaceMuted,
                ).forEach { (bg, bgColor) ->
                    assertContrast("$theme $fg on $bg", fgColor, bgColor, TEXT_MIN)
                }
            }
        }
    }

    @Test
    fun onColors_onTheirContainers_meetsAa() {
        themes.forEach { (theme, c) ->
            assertContrast("$theme onPrimary on primary", c.onPrimary, c.primary, TEXT_MIN)
            assertContrast(
                "$theme onPrimaryContainer on primaryContainer",
                c.onPrimaryContainer,
                c.primaryContainer,
                TEXT_MIN,
            )
        }
    }

    @Test
    fun controlsAndAccent_onBackgrounds_meetNonText3() {
        themes.forEach { (theme, c) ->
            listOf("outlineStrong" to c.outlineStrong, "accent" to c.accent).forEach { (fg, fgColor) ->
                listOf("background" to c.background, "surface" to c.surface).forEach { (bg, bgColor) ->
                    assertContrast("$theme $fg on $bg", fgColor, bgColor, NON_TEXT_MIN)
                }
            }
        }
    }

    /** T-081/T-082: pairs the components actually draw beyond the base text/background matrix. */
    @Test
    fun componentTextPairs_meetAa() {
        themes.forEach { (theme, c) ->
            // Text buttons, links, quiet-hour times, selected sub-tab.
            val backgrounds =
                listOf(
                    "background" to c.background,
                    "surface" to c.surface,
                    "surfaceMuted" to c.surfaceMuted,
                )
            backgrounds.forEach { (bg, bgColor) ->
                assertContrast("$theme primary text on $bg", c.primary, bgColor, TEXT_MIN)
            }
            // Destructive button and form validation text.
            listOf("background" to c.background, "surface" to c.surface).forEach { (bg, bgColor) ->
                assertContrast("$theme error text on $bg", c.error, bgColor, TEXT_MIN)
            }
            assertContrast("$theme snackbar text", c.onInverseSurface, c.inverseSurface, TEXT_MIN)
            // Selected chips, segments and tags: label colors on the selection container.
            assertContrast("$theme textPrimary on primaryContainer", c.textPrimary, c.primaryContainer, TEXT_MIN)
        }
    }

    /**
     * The selected P19 segment is filled with `primary` (no room for a check icon), so it must stand out from the
     * unselected `surface` segments by more than hue (WCAG 1.4.1 / 1.4.11).
     */
    @Test
    fun primarySelection_onSurface_meetsNonText3() {
        themes.forEach { (theme, c) ->
            assertContrast("$theme primary on surface", c.primary, c.surface, NON_TEXT_MIN)
        }
    }

    @Test
    fun contrastRatio_matchesWcagReferenceValues() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.01)
        assertEquals(1.0, contrastRatio(Color.White, Color.White), 0.0001)
        // #767676 on white is the classic 4.54:1 reference.
        assertEquals(4.54, contrastRatio(Color(0xFF767676), Color.White), 0.01)
    }

    private fun assertContrast(
        label: String,
        foreground: Color,
        background: Color,
        minimum: Double,
    ) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$label: contrast %.2f < %.1f".format(ratio, minimum), ratio >= minimum)
    }

    private companion object {
        const val TEXT_MIN = 4.5
        const val NON_TEXT_MIN = 3.0

        fun contrastRatio(
            a: Color,
            b: Color,
        ): Double {
            val la = relativeLuminance(a)
            val lb = relativeLuminance(b)
            return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        }

        /** WCAG relative luminance of an opaque sRGB color. */
        fun relativeLuminance(color: Color): Double {
            fun channel(v: Float): Double {
                val c = v.toDouble()
                return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        }
    }
}
