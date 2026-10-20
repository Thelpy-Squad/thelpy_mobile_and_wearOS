package pl.thelpy.core.designsystem.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.DarkThelpyColors
import pl.thelpy.core.designsystem.theme.LightThelpyColors
import pl.thelpy.core.designsystem.theme.LocalThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.toColorScheme
import java.io.File
import kotlin.math.abs

/**
 * T-015 acceptance "no `error` color used anywhere in these components" (also covers the T-016 data viz: stress is
 * information, never an alarm). Two checks:
 * 1. Rendering: every state of every component is drawn with the `error` token (Thelpy and Material) replaced by a
 *    sentinel magenta; no pixel may have that color.
 * 2. Source: the component files never reference an `error` color or a hardcoded red.
 */
@RunWith(AndroidJUnit4::class)
class NoErrorColorTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun renderedComponents_neverUseTheErrorColor() {
        var sampleIndex by mutableIntStateOf(0)
        var dark by mutableStateOf(false)
        composeRule.setContent {
            val colors = sentinelColors(if (dark) DarkThelpyColors else LightThelpyColors)
            CompositionLocalProvider(LocalThelpyColors provides colors) {
                MaterialTheme(colorScheme = colors.toColorScheme()) {
                    Column(Modifier.fillMaxSize().background(colors.background)) {
                        ContentSamples[sampleIndex].second()
                        DataVizSamples[sampleIndex % DataVizSamples.size]()
                    }
                }
            }
        }
        listOf(false, true).forEach { theme ->
            ContentSamples.indices.forEach { index ->
                dark = theme
                sampleIndex = index
                composeRule.waitForIdle()
                val sentinelPixels = countSentinelPixels()
                val name = ContentSamples[index].first
                assertTrue("$name (dark=$theme) draws $sentinelPixels pixels in the error color", sentinelPixels == 0)
            }
        }
    }

    @Test
    fun sentinel_isDetectedWhenTheErrorColorIsDrawn() {
        composeRule.setContent {
            val colors = sentinelColors(LightThelpyColors)
            CompositionLocalProvider(LocalThelpyColors provides colors) {
                Box(Modifier.size(10.dp).background(LocalThelpyColors.current.error))
            }
        }
        assertTrue(countSentinelPixels() > 0)
    }

    @Test
    fun componentSources_neverReferenceErrorOrRed() {
        val forbidden = listOf(Regex("""\.error\b"""), Regex("""Color\.Red\b"""), Regex("""0x[0-9A-Fa-f]{2}FF0000\b"""))
        COMPONENT_FILES.forEach { fileName ->
            val file = File(SOURCE_DIR, fileName)
            assertTrue("missing $file", file.isFile)
            file.readLines().forEachIndexed { line, text ->
                forbidden.forEach { regex ->
                    assertTrue("$fileName:${line + 1} uses a forbidden color: $text", !regex.containsMatchIn(text))
                }
            }
        }
    }

    /** Draws the activity content into a bitmap (software canvas; PixelCopy is not available on Robolectric). */
    private fun countSentinelPixels(): Int {
        composeRule.waitForIdle()
        val view = composeRule.activity.findViewById<View>(android.R.id.content)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread { view.draw(Canvas(bitmap)) }
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { Color(it).isSentinel() }
    }

    private fun sentinelColors(base: ThelpyColors) = base.copy(error = Sentinel)

    private fun Color.isSentinel(): Boolean =
        abs(red - Sentinel.red) < TOLERANCE &&
            abs(green - Sentinel.green) < TOLERANCE &&
            abs(blue - Sentinel.blue) < TOLERANCE

    private companion object {
        val Sentinel = Color(0xFFFF00FF)
        const val TOLERANCE = 0.02f
        const val SOURCE_DIR = "src/main/kotlin/pl/thelpy/core/designsystem/component"
        val COMPONENT_FILES =
            listOf(
                "WidgetCard.kt",
                "SessionCard.kt",
                "MomentCard.kt",
                "TaskItem.kt",
                "HelplineRow.kt",
                "EmptyState.kt",
                "ThelpyBanner.kt",
                "ThelpySnackbarHost.kt",
                "ThelpyBottomSheet.kt",
                "ContentSupport.kt",
                "TensionChart.kt",
                "MoodHistory.kt",
            )
        val DataVizSamples =
            listOf<@Composable () -> Unit>(
                { TensionChart(series = SampleTensionSeries, markerIndex = 15, timeLabel = "14:32") },
                { MoodHistory(days = SampleMonthMoods, mode = MoodHistoryMode.Month) },
            )
    }
}
