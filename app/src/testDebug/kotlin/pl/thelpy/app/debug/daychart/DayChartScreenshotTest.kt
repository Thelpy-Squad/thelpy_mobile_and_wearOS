package pl.thelpy.app.debug.daychart

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureDark
import pl.thelpy.core.testing.captureLight

/**
 * "Wykres dnia" baselines in `app/src/test/screenshots/`: the whole screen for the synthetic day (light and dark) and the
 * zoomed window (light), and the two sheet bodies rendered as content (the modal itself is not captured). Polish
 * qualifier, phone width.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class DayChartScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    @Config(qualifiers = "pl")
    fun dayChartFullDay() {
        val state = sampleDayChartContent()
        captureLight("day_chart_full", heightDp = SCREEN_HEIGHT_DP) {
            ThelpyTheme { DayChartScreen(state = state, onEvent = {}, onBack = {}) }
        }
        captureDark("day_chart_full", heightDp = SCREEN_HEIGHT_DP) {
            ThelpyTheme { DayChartScreen(state = state, onEvent = {}, onBack = {}) }
        }
    }

    @Test
    @Config(qualifiers = "pl")
    fun dayChartZoom() {
        val state = sampleDayChartContent(mode = ChartMode.ZOOM)
        captureLight("day_chart_zoom", heightDp = SCREEN_HEIGHT_DP) {
            ThelpyTheme { DayChartScreen(state = state, onEvent = {}, onBack = {}) }
        }
    }

    @Test
    @Config(qualifiers = "pl")
    fun dayChartSignalSheet() {
        val signal = sampleDayChartData().signals.first()
        captureLight("day_chart_signal_sheet", heightDp = SHEET_HEIGHT_DP) {
            ThelpyTheme { SheetBody { SignalDetails(signal) } }
        }
    }

    @Test
    @Config(qualifiers = "pl")
    fun dayChartSurveySheet() {
        val survey = sampleDayChartData().surveys.first()
        captureLight("day_chart_survey_sheet", heightDp = SHEET_HEIGHT_DP) {
            ThelpyTheme { SheetBody { SurveyDetails(survey) } }
        }
    }

    /** The sheet's content on the sheet's surface, with the sheet's padding. */
    @Composable
    private fun SheetBody(content: @Composable () -> Unit) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(ThelpyTheme.colors.surface)
                    .padding(ThelpyTheme.spacing.screenHorizontal),
        ) {
            content()
        }
    }

    private companion object {
        /** The whole screen: top bar, picker, modes, the chart with its legend, summary and hint. */
        const val SCREEN_HEIGHT_DP = 1_250

        /** A sheet body: a few caption lines or the survey answer. */
        const val SHEET_HEIGHT_DP = 320
    }
}
