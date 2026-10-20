package pl.thelpy.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Material mapping of SPEC §3.1/§3.2 (T-011). */
class ThemeMappingTest {
    @Test
    fun colorScheme_mapsSpecSlots_bothThemes() {
        listOf(LightThelpyColors, DarkThelpyColors).forEach { c ->
            val s = c.toColorScheme()
            assertEquals(c.primary, s.primary)
            assertEquals(c.onPrimary, s.onPrimary)
            assertEquals(c.primaryContainer, s.primaryContainer)
            assertEquals(c.onPrimaryContainer, s.onPrimaryContainer)
            assertEquals(c.secondary, s.secondary)
            assertEquals(c.background, s.background)
            assertEquals(c.textPrimary, s.onBackground)
            assertEquals(c.surface, s.surface)
            assertEquals(c.textPrimary, s.onSurface)
            assertEquals(c.surfaceMuted, s.surfaceVariant)
            assertEquals(c.textSecondary, s.onSurfaceVariant)
            assertEquals(c.outlineStrong, s.outline)
            assertEquals(c.outline, s.outlineVariant)
            assertEquals(c.error, s.error)
            assertEquals(c.inverseSurface, s.inverseSurface)
            assertEquals(c.onInverseSurface, s.inverseOnSurface)
            assertEquals(c.scrim, s.scrim)
        }
    }

    @Test
    fun colorScheme_hasNoNonThelpyColors() {
        listOf(LightThelpyColors, DarkThelpyColors).forEach { c ->
            val tokens = c.namedTokens().map { it.second }.toSet()
            val s = c.toColorScheme()
            val slots =
                listOf(
                    s.primary,
                    s.onPrimary,
                    s.primaryContainer,
                    s.onPrimaryContainer,
                    s.inversePrimary,
                    s.secondary,
                    s.onSecondary,
                    s.secondaryContainer,
                    s.onSecondaryContainer,
                    s.tertiary,
                    s.onTertiary,
                    s.tertiaryContainer,
                    s.onTertiaryContainer,
                    s.background,
                    s.onBackground,
                    s.surface,
                    s.onSurface,
                    s.surfaceVariant,
                    s.onSurfaceVariant,
                    s.surfaceTint,
                    s.inverseSurface,
                    s.inverseOnSurface,
                    s.error,
                    s.onError,
                    s.errorContainer,
                    s.onErrorContainer,
                    s.outline,
                    s.outlineVariant,
                    s.scrim,
                    s.surfaceBright,
                    s.surfaceDim,
                    s.surfaceContainerLowest,
                    s.surfaceContainerLow,
                    s.surfaceContainer,
                    s.surfaceContainerHigh,
                    s.surfaceContainerHighest,
                )
            slots.forEachIndexed { i, slot -> assertTrue("slot #$i ${slot.hex()} is not a token", slot in tokens) }
        }
    }

    @Test
    fun tokens_derivedValues_followSpec() {
        listOf(LightThelpyColors, DarkThelpyColors).forEach { c ->
            assertEquals(c.textPrimary, c.inverseSurface)
            assertEquals(c.background, c.onInverseSurface)
        }
        assertEquals(Color(0x52161A18), LightThelpyColors.scrim)
        assertEquals(Color(0x8F000000), DarkThelpyColors.scrim)
        assertFalse(LightThelpyColors.isDark)
        assertTrue(DarkThelpyColors.isDark)
        assertSame(DarkThelpyColors, thelpyColors(darkTheme = true))
        assertSame(LightThelpyColors, thelpyColors(darkTheme = false))
    }

    @Test
    fun typography_matchesSpecScale() {
        val t = DefaultThelpyTypography

        data class Row(
            val size: Int,
            val line: Int,
            val weight: FontWeight,
        )
        val expected =
            mapOf(
                t.display to Row(32, 40, FontWeight.W600),
                t.headline to Row(24, 32, FontWeight.W600),
                t.title to Row(20, 28, FontWeight.W600),
                t.titleSmall to Row(16, 24, FontWeight.W600),
                t.body to Row(16, 24, FontWeight.W400),
                t.bodySmall to Row(14, 20, FontWeight.W400),
                t.label to Row(14, 20, FontWeight.W500),
                t.caption to Row(12, 16, FontWeight.W500),
            )
        expected.forEach { (style, row) ->
            assertEquals(row.size.sp, style.fontSize)
            assertEquals(row.line.sp, style.lineHeight)
            assertEquals(row.weight, style.fontWeight)
            assertSame(FigtreeFontFamily, style.fontFamily)
        }
        assertEquals((-0.01).em, t.display.letterSpacing)
    }

    @Test
    fun materialTypography_mapsSpecSlots_andUsesFigtreeEverywhere() {
        val t = DefaultThelpyTypography
        val m = t.toMaterialTypography()
        assertEquals(t.display, m.displaySmall)
        assertEquals(t.headline, m.headlineSmall)
        assertEquals(t.title, m.titleLarge)
        assertEquals(t.titleSmall, m.titleMedium)
        assertEquals(t.body, m.bodyLarge)
        assertEquals(t.bodySmall, m.bodyMedium)
        assertEquals(t.label, m.labelLarge)
        assertEquals(t.caption, m.labelMedium)
        assertEquals(t.caption, m.bodySmall)
        listOf(
            m.displayLarge,
            m.displayMedium,
            m.headlineLarge,
            m.headlineMedium,
            m.titleSmall,
            m.labelSmall,
        ).forEach { assertSame(FigtreeFontFamily, it.fontFamily) }
    }
}
