package pl.thelpy.app.debug.daychart

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.ModelSignal
import pl.thelpy.core.model.SurveyTrigger
import kotlin.math.abs

/**
 * The taps of the day chart: which marker, or which time, a tap on the canvas means. Pure JVM, a density of 1 and a
 * canvas 1000 px wide; the synthetic sample day (see DayChartSamples.kt) has its markers at 10:00, 11:20, 11:40, 18:00
 * and 18:20.
 */
class DayChartTapTest {
    private val data = sampleDayChartData()
    private val signal: ModelSignal = data.signals.first()
    private val alert: SurveyMarker = data.surveys.first { it.trigger == SurveyTrigger.ALERT }

    private fun fullDay(): ChartLayout = ChartLayout(Density(1f), WIDTH_PX, TimeSpan(data.startMs, data.endMs))

    private fun zoomAt(startMs: Long): ChartLayout =
        ChartLayout(Density(1f), WIDTH_PX, TimeSpan(startMs, startMs + ZOOM_WINDOW_MS))

    /** The middle of the signal lane, and of the survey lane, and of the heart-rate panel, in pixels. */
    private fun ChartLayout.signalLaneY(): Float = (lanes.top + lanes.middle) / 2f

    private fun ChartLayout.surveyLaneY(): Float = (lanes.middle + lanes.bottom) / 2f

    private fun ChartLayout.heartRateY(): Float = hr.middle

    /** The day's time [hour]:[minute] (Warsaw, on a day without a change) in epoch ms. */
    private fun at(
        hour: Int,
        minute: Int,
    ): Long = data.startMs + (hour * MINUTES_PER_HOUR + minute) * ONE_MINUTE_MS

    @Test
    fun aTapOnASignalMarkerOfTheFullDaySelectsThatSignal() {
        val layout = fullDay()
        val tap = Offset(layout.x(signal.t.toEpochMilli()), layout.signalLaneY())

        assertEquals(DayChartEvent.SelectSignal(signal.t), chartTapEvent(layout, data, ChartMode.FULL_DAY, tap))
    }

    @Test
    fun aTapOnASurveyMarkerOfTheFullDaySelectsThatSurvey() {
        val layout = fullDay()
        val tap = Offset(layout.x(alert.tMs), layout.surveyLaneY())

        assertEquals(DayChartEvent.SelectSurvey(alert.id), chartTapEvent(layout, data, ChartMode.FULL_DAY, tap))
    }

    @Test
    fun aTapElsewhereOnTheFullDayZoomsToThatTime() {
        val layout = fullDay()
        val tap = Offset(layout.x(at(14, 0)), layout.heartRateY())

        val zoom = chartTapEvent(layout, data, ChartMode.FULL_DAY, tap) as DayChartEvent.ZoomAt

        assertTrue(abs(zoom.tMs - at(14, 0)) < ONE_MINUTE_MS)
    }

    @Test
    fun aTapOutsideTheToleranceOfEveryMarkerZoomsOnTheFullDay() {
        val layout = fullDay()
        val tap = Offset(layout.x(at(3, 0)), layout.signalLaneY())

        assertTrue(chartTapEvent(layout, data, ChartMode.FULL_DAY, tap) is DayChartEvent.ZoomAt)
    }

    @Test
    fun inTheZoomAMarkerInTheWindowIsSelectedAtItsPixel() {
        val layout = zoomAt(at(10, 0))
        val tap = Offset(layout.x(signal.t.toEpochMilli()), layout.signalLaneY())

        assertEquals(DayChartEvent.SelectSignal(signal.t), chartTapEvent(layout, data, ChartMode.ZOOM, tap))
    }

    @Test
    fun inTheZoomThePixelsMapToTheWindowFromItsStart() {
        val layout = zoomAt(at(10, 0))
        val quarter = layout.x(at(10, 30))

        assertTrue(abs(layout.tAt(quarter) - at(10, 30)) < ONE_MINUTE_MS)
    }

    @Test
    fun inTheZoomATapAwayFromTheMarkersIsNothingAndNoZoomHappens() {
        val layout = zoomAt(at(10, 0))
        val away = layout.x(at(10, 30))

        assertNull(chartTapEvent(layout, data, ChartMode.ZOOM, Offset(away, layout.signalLaneY())))
        assertNull(chartTapEvent(layout, data, ChartMode.ZOOM, Offset(away, layout.heartRateY())))
    }

    private companion object {
        const val WIDTH_PX = 1_000f
        const val ONE_MINUTE_MS = 60_000L
        const val MINUTES_PER_HOUR = 60L
    }
}
