package pl.thelpy.core.designsystem.theme

import android.app.Application
import android.content.ContentResolver
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** `ThelpyTheme` and its token access points (T-012). */
@RunWith(AndroidJUnit4::class)
class ThelpyThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resolver get() = ApplicationProvider.getApplicationContext<Application>().contentResolver

    private class Captured(
        val colors: ThelpyColors,
        val typography: ThelpyTypography,
        val spacing: ThelpySpacing,
        val shapes: ThelpyShapes,
        val sizes: ThelpySizes,
        val materialPrimary: Color,
        val materialBackground: Color,
        val materialTypography: Typography,
        val materialShapes: Shapes,
    )

    private fun capture(darkTheme: Boolean? = null): Captured {
        var captured: Captured? = null
        composeRule.setContent {
            val content = @Composable {
                captured =
                    Captured(
                        colors = ThelpyTheme.colors,
                        typography = ThelpyTheme.typography,
                        spacing = ThelpyTheme.spacing,
                        shapes = ThelpyTheme.shapes,
                        sizes = ThelpyTheme.sizes,
                        materialPrimary = MaterialTheme.colorScheme.primary,
                        materialBackground = MaterialTheme.colorScheme.background,
                        materialTypography = MaterialTheme.typography,
                        materialShapes = MaterialTheme.shapes,
                    )
            }
            if (darkTheme ==
                null
            ) {
                ThelpyTheme(content = content)
            } else {
                ThelpyTheme(darkTheme = darkTheme, content = content)
            }
        }
        composeRule.waitForIdle()
        return checkNotNull(captured)
    }

    @Test
    fun lightTheme_providesLightTokensAndMaterialMapping() {
        val c = capture(darkTheme = false)
        assertSame(LightThelpyColors, c.colors)
        assertEquals(LightThelpyColors.primary, c.materialPrimary)
        assertEquals(LightThelpyColors.background, c.materialBackground)
        assertSame(DefaultThelpyTypography, c.typography)
        assertEquals(DefaultThelpyTypography.toMaterialTypography(), c.materialTypography)
        assertEquals(DefaultThelpyShapes.toMaterialShapes(), c.materialShapes)
        assertSame(DefaultThelpySpacing, c.spacing)
        assertSame(DefaultThelpyShapes, c.shapes)
        assertSame(DefaultThelpySizes, c.sizes)
    }

    @Test
    fun darkTheme_providesDarkTokens() {
        val c = capture(darkTheme = true)
        assertSame(DarkThelpyColors, c.colors)
        assertEquals(DarkThelpyColors.primary, c.materialPrimary)
        assertEquals(DarkThelpyColors.background, c.materialBackground)
    }

    @Test
    @Config(qualifiers = "night")
    fun defaultDarkTheme_followsSystemNight() {
        assertSame(DarkThelpyColors, capture().colors)
    }

    @Test
    fun defaultDarkTheme_followsSystemDay() {
        assertSame(LightThelpyColors, capture().colors)
    }

    @Test
    fun spacing_matchesSpec() {
        val s = ThelpyTheme.spacing
        assertEquals(
            listOf(4.dp, 8.dp, 12.dp, 16.dp, 20.dp, 24.dp, 32.dp, 48.dp),
            listOf(s.xs, s.s, s.m, s.l, s.screen, s.xl, s.xxl, s.xxxl),
        )
        assertEquals(20.dp, s.screenHorizontal)
        assertEquals(12.dp, s.cardGap)
        assertEquals(16.dp, s.cardPadding)
        assertEquals(24.dp, s.section)
    }

    @Test
    fun shapes_matchSpec() {
        val s = ThelpyTheme.shapes
        assertEquals(RoundedCornerShape(8.dp), s.small)
        assertEquals(RoundedCornerShape(16.dp), s.medium)
        assertEquals(RoundedCornerShape(24.dp), s.large)
        assertEquals(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), s.bottomSheet)
        assertSame(CircleShape, s.full)
        val m = s.toMaterialShapes()
        assertEquals(s.small, m.extraSmall)
        assertEquals(s.small, m.small)
        assertEquals(s.medium, m.medium)
        assertEquals(s.large, m.large)
        assertEquals(s.large, m.extraLarge)
    }

    @Test
    fun sizes_matchSpec() {
        val s = ThelpyTheme.sizes
        assertEquals(48.dp, s.minTouchTarget)
        assertEquals(56.dp, s.buttonHeight)
        assertEquals(40.dp, s.buttonHeightSmall)
        assertEquals(40.dp, s.chipHeight)
        assertEquals(1.dp, s.border)
    }

    @Test
    fun reducedMotion_onlyWhenScaleIsZero() {
        assertTrue(isReducedMotion(0f))
        assertFalse(isReducedMotion(0.5f))
        assertFalse(isReducedMotion(1f))
    }

    @Test
    fun rememberReducedMotion_readsAndFollowsAnimatorDurationScale() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val reduced = mutableStateOf<Boolean?>(null)
        var composeResolver: ContentResolver? = null
        composeRule.setContent {
            composeResolver = LocalContext.current.contentResolver
            reduced.value = rememberReducedMotion()
        }
        composeRule.runOnIdle { assertEquals(false, reduced.value) }
        val observed = checkNotNull(composeResolver)

        observed.setAnimatorScaleAndNotify(0f)
        composeRule.runOnIdle { assertEquals(true, reduced.value) }

        observed.setAnimatorScaleAndNotify(1f)
        composeRule.runOnIdle { assertEquals(false, reduced.value) }
    }

    @Test
    fun rememberReducedMotion_trueWhenAnimationsOff() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val reduced = mutableStateOf<Boolean?>(null)
        composeRule.setContent { reduced.value = rememberReducedMotion() }
        composeRule.runOnIdle { assertEquals(true, reduced.value) }
    }

    /** Robolectric's settings shadow does not notify observers by itself; the platform does. */
    private fun ContentResolver.setAnimatorScaleAndNotify(scale: Float) {
        Settings.Global.putFloat(this, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        notifyChange(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), null)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
