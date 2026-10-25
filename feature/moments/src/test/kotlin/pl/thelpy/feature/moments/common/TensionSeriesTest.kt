package pl.thelpy.feature.moments.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.SensorWindow
import java.time.Duration
import java.time.Instant

class TensionSeriesTest {
    private val startedAt = Instant.parse("2026-03-02T13:32:00Z")
    private val baseline = Baseline(startedAt, rmssdMedian = 40.0, rmssdMad = 5.0, hrMedian = 70.0, hrMad = 4.0, 7)

    private fun window(
        minute: Long,
        rmssd: Double = 40.0,
        meanHr: Double = 70.0,
        valid: Boolean = true,
    ) = SensorWindow(TensionSeries.from(startedAt).plus(Duration.ofMinutes(minute)), rmssd, meanHr, null, 0.1, valid)

    private fun calmMinutes() = (0L until TensionSeries.BUCKETS).map { window(it) }

    @Test
    fun noBaseline_noSeries() {
        assertNull(TensionSeries.build(calmMinutes(), baseline = null, startedAt = startedAt))
    }

    @Test
    fun tooLittleData_noSeries() {
        val windows = (0L until TensionSeries.MIN_FILLED_BUCKETS - 1L).map { window(it) }
        assertNull(TensionSeries.build(windows, baseline, startedAt))
    }

    @Test
    fun atBaseline_isLowInTheScale_andStressRisesToTheTop() {
        val windows =
            calmMinutes().map {
                if (it.windowStart == startedAt) it.copy(rmssd = 20.0, meanHr = 86.0) else it
            }
        val tension = requireNotNull(TensionSeries.build(windows, baseline, startedAt))
        val series = tension.values
        assertEquals(TensionSeries.BUCKETS, series.size)
        assertTrue(tension.muted.none { it })
        // Score 0 → (0 − (−1)) / 3.5.
        assertEquals(1f / 3.5f, series.first(), 0.001f)
        // rmssd 4 MAD below, HR 4 MAD above → clamped at 1.
        assertEquals(1f, series[TensionSeries.MARKER_INDEX], 0.001f)
        assertTrue(series.all { it in 0f..1f })
    }

    @Test
    fun outOfRangeWindows_areIgnored_andGapsTakeTheNearestValue() {
        val windows =
            (5L until 20L).map { window(it, rmssd = 40.0 - it) } +
                window(-1, rmssd = 0.0) +
                window(TensionSeries.BUCKETS.toLong(), rmssd = 0.0)
        val series = requireNotNull(TensionSeries.build(windows, baseline, startedAt)).values
        // Leading gap takes the first value, trailing gap the last one.
        assertEquals(series[5], series[0], 0f)
        assertEquals(series[19], series[29], 0f)
        assertTrue(series[19] > series[5])
    }

    @Test
    fun rejectedWindows_fillTheirMinutesMuted_butNeverOverrideValidOnes() {
        // D-086: minutes 0..9 valid and calm; 10..19 only rejected (wrist moved) and tense; minute 5 also has a
        // rejected tense window, which must not change the valid value.
        val windows =
            (0L until 10L).map { window(it) } +
                (10L until 20L).map { window(it, rmssd = 20.0, meanHr = 86.0, valid = false) } +
                window(5, rmssd = 20.0, meanHr = 86.0, valid = false)
        val tension = requireNotNull(TensionSeries.build(windows, baseline, startedAt))

        assertEquals(List(10) { false } + List(10) { true } + List(10) { true }, tension.muted)
        assertEquals(tension.values[0], tension.values[5], 0f)
        assertEquals(1f, tension.values[15], 0.001f)
        // The trailing gap takes minute 19's value and mark.
        assertEquals(tension.values[19], tension.values[29], 0f)
        assertTrue(tension.anyMuted)
    }

    @Test
    fun onlyRejectedWindows_stillGiveAChart_allMuted() {
        val windows = (0L until TensionSeries.BUCKETS).map { window(it, valid = false) }
        val tension = requireNotNull(TensionSeries.build(windows, baseline, startedAt))
        assertTrue(tension.muted.all { it })
    }

    @Test
    fun twoWindowsInOneMinute_areAveraged() {
        val start = TensionSeries.from(startedAt)
        val windows =
            calmMinutes() +
                SensorWindow(start.plusSeconds(30), rmssd = 40.0, meanHr = 77.0, null, 0.1, valid = true)
        val series = requireNotNull(TensionSeries.build(windows, baseline, startedAt)).values
        // Minute 0: scores 0 and (0 + 1.75) / 2 → mean 0.4375.
        assertEquals((0.4375f + 1f) / 3.5f, series[0], 0.001f)
    }
}
