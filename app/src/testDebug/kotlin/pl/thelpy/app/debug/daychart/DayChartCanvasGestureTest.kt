package pl.thelpy.app.debug.daychart

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * A drag on the zoomed chart keeps panning while the finger moves. The window moves on each PanWindow, so the screen is
 * idled between the moves of the finger, as it is on a device: a drag that restarts with the window moves by its first
 * move only.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class DayChartCanvasGestureTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "w412dp-h2000dp")
    fun aDragToTheLeftOnTheZoomKeepsPanningWhileTheFingerMoves() {
        var state by mutableStateOf<DayChartUiState>(sampleDayChartContent(mode = ChartMode.ZOOM))
        composeRule.setContent {
            ThelpyTheme {
                DayChartScreen(
                    state = state,
                    onEvent = { event -> state = state.applying(event) },
                    onBack = {},
                )
            }
        }
        val before = (state as DayChartUiState.Content).windowStartMs
        val canvas = composeRule.onNodeWithTag(DAY_CHART_CANVAS_TAG)
        val step = with(composeRule.density) { STEP_DP.dp.toPx() }

        canvas.performTouchInput { down(center) }
        composeRule.waitForIdle()
        repeat(STEPS) { index ->
            canvas.performTouchInput { moveTo(Offset(center.x - (index + 1) * step, center.y)) }
            composeRule.waitForIdle()
        }
        canvas.performTouchInput { up() }
        composeRule.waitForIdle()

        val after = (state as DayChartUiState.Content).windowStartMs
        assertTrue("window moved by ${after - before} ms", after - before > TEN_MINUTES_MS)
    }

    /** The state after [event], as the view model would answer a window move; other events change nothing here. */
    private fun DayChartUiState.applying(event: DayChartEvent): DayChartUiState {
        if (this !is DayChartUiState.Content || event !is DayChartEvent.PanWindow) return this
        return copy(windowStartMs = clampWindowStart(event.toStartMs, data))
    }

    private companion object {
        const val TEN_MINUTES_MS = 600_000L
        const val STEPS = 4
        const val STEP_DP = 20f
    }
}
