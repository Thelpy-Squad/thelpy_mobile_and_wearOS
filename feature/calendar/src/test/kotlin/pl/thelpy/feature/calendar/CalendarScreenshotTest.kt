package pl.thelpy.feature.calendar

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants

/** Kalendarz states (D-097), each light, dark and font scale 2: `src/test/screenshots/calendar_<state>_<variant>.png`. */
@RunWith(AndroidJUnit4::class)
class CalendarScreenshotTest {
    /** Today (Thursday 19 March) rated, with a visit, feelings below the grid. */
    @Test
    fun content() = captureAllVariants("calendar_content") { Calendar(CalendarPreviewData.content()) }

    /** Today not rated yet: "Oceń dzień". */
    @Test
    fun rateToday() =
        captureAllVariants("calendar_rate_today") { Calendar(CalendarPreviewData.content(todayRated = false)) }

    /** Another day selected: a past session day. */
    @Test
    fun pastVisit() =
        captureAllVariants("calendar_past_visit") {
            Calendar(CalendarPreviewData.content(selected = CalendarPreviewData.today.minusDays(7)))
        }

    @Test
    fun empty() = captureAllVariants("calendar_empty") { Calendar(CalendarUiState.Empty(canRate = true)) }

    @Test
    fun loading() = captureAllVariants("calendar_loading") { Calendar(CalendarUiState.Loading) }

    @Composable
    private fun Calendar(state: CalendarUiState) {
        ThelpyTheme { CalendarScreen(state = state, onEvent = {}) }
    }
}
