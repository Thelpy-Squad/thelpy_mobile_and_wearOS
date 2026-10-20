package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.testing.captureAllVariants

/** T-016 baselines: `src/test/screenshots/{tension_chart,mood_history}_*_{light,dark,font2x}.png`. */
@RunWith(AndroidJUnit4::class)
class DataVizScreenshotTest {
    private fun capture(
        name: String,
        content: @Composable () -> Unit,
    ) {
        captureAllVariants(name, heightDp = FRAME_HEIGHT_DP) {
            ThelpyPreviewBackdrop(Modifier.fillMaxSize()) { content() }
        }
    }

    @Test
    fun tensionChart_withAxisAndMarker() {
        capture("tension_chart_axis") {
            TensionChart(series = SampleTensionSeries, markerIndex = 15, timeLabel = "14:32")
        }
    }

    @Test
    fun tensionChart_compact() {
        capture("tension_chart_compact") {
            TensionChart(series = SampleTensionSeries, markerIndex = 15, showAxis = false)
        }
    }

    @Test
    fun tensionChart_extremesWithoutMarker() {
        capture("tension_chart_extremes") {
            TensionChart(series = List(31) { if (it % 2 == 0) 0f else 1f })
        }
    }

    @Test
    fun tensionChart_empty() {
        capture("tension_chart_empty") { TensionChart(series = emptyList()) }
    }

    @Test
    fun moodHistory_week() {
        capture("mood_history_week") { MoodHistory(days = SampleWeekMoods) }
    }

    @Test
    fun moodHistory_month() {
        capture("mood_history_month") { MoodHistory(days = SampleMonthMoods, mode = MoodHistoryMode.Month) }
    }

    @Test
    fun moodHistory_allFaces() {
        capture("mood_history_faces") {
            MoodHistory(days = (1..5).map { DayMood(label = it.toString(), face = it) } + DayMood("–", null))
        }
    }

    private companion object {
        /** Components only need a strip of the phone frame; tall enough for font scale 2. */
        const val FRAME_HEIGHT_DP = 480
    }
}
