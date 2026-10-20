package pl.thelpy.core.sensing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant

class NaiveStressDetectorTest {
    private val detector = NaiveStressDetector()
    private val start: Instant = TestClock.DEFAULT_INSTANT

    /** Limits: rmssd < 40 − 1.5·4 = 34, meanHr > 70 + 1.5·2 = 73. */
    private val baseline =
        Baseline(
            computedAt = start,
            rmssdMedian = 40.0,
            rmssdMad = 4.0,
            hrMedian = 70.0,
            hrMad = 2.0,
            daysOfData = 7,
        )

    @Test
    fun version_isStable() {
        assertEquals("naive-1", detector.version)
    }

    @Test
    fun baseline_medianAndNormalConsistentMad() {
        // rmssd 30..50 step 1 (median 40, MAD 5 → 7.413); meanHr 60..80 (median 70, MAD 5 → 7.413).
        val history = (0..20).map { window(it, rmssd = 30.0 + it, hr = 60.0 + it) }
        val result = BaselineCalculator(minValidWindows = 21).compute(history)
        checkNotNull(result)
        assertEquals(40.0, result.rmssdMedian, 1e-9)
        assertEquals(5.0 * 1.4826, result.rmssdMad, 1e-9)
        assertEquals(70.0, result.hrMedian, 1e-9)
        assertEquals(5.0 * 1.4826, result.hrMad, 1e-9)
        assertEquals(start.plusSeconds(20 * 30L + 60), result.computedAt)
        assertEquals(1, result.daysOfData)
    }

    @Test
    fun baseline_rawMad_withScaleOne() {
        val history = listOf(10.0, 20.0, 30.0, 40.0).mapIndexed { i, v -> window(i, rmssd = v, hr = v) }
        val result = checkNotNull(BaselineCalculator(minValidWindows = 4, madScale = 1.0).compute(history))
        assertEquals(25.0, result.rmssdMedian, 1e-9)
        assertEquals(10.0, result.rmssdMad, 1e-9)
    }

    @Test
    fun baseline_ignoresInvalidWindows_andNeedsEnoughValidOnes() {
        val valid = (0 until 60).map { window(it, rmssd = 40.0, hr = 70.0) }
        val invalid = (60 until 100).map { window(it, rmssd = 5.0, hr = 150.0, valid = false) }
        val result = checkNotNull(detector.computeBaseline(invalid + valid))
        assertEquals(40.0, result.rmssdMedian, 1e-9)
        assertEquals(70.0, result.hrMedian, 1e-9)
        assertNull(detector.computeBaseline(valid.drop(1) + invalid))
        assertNull(detector.computeBaseline(emptyList()))
    }

    @Test
    fun baseline_daysOfData_countsWarsawDates() {
        // 2026-03-02T22:30Z is 23:30 in Warsaw (same day); 23:30Z is 00:30 on 2026-03-03.
        val day = Instant.parse("2026-03-02T22:30:00Z")
        val history =
            listOf(day, day.plusSeconds(3600), day.plusSeconds(86_400 * 2)).map {
                SensorWindow(it, rmssd = 40.0, meanHr = 70.0, edaLevel = null, motion = 0.0, valid = true)
            }
        assertEquals(3, BaselineCalculator(minValidWindows = 1).compute(history)?.daysOfData)
    }

    @Test
    fun singleQualifyingWindow_noCandidate() {
        val windows = listOf(rest(0), stress(1), rest(2))
        assertEquals(emptyList<Any>(), detector.detect(windows, baseline))
    }

    @Test
    fun twoConsecutiveQualifyingWindows_oneCandidate() {
        val windows = listOf(rest(0), stress(1), stress(2), rest(3))
        val candidate = detector.detect(windows, baseline).single()
        assertEquals(start.plusSeconds(30), candidate.startedAt)
        assertEquals(start.plusSeconds(60 + 60), candidate.endedAt)
        assertEquals("naive-1", candidate.detectorVersion)
        assertEquals(detector.params.baseConfidence, candidate.confidence)
    }

    @Test
    fun longEpisode_oneCandidate_untilEnd() {
        val windows = (0 until 10).map { stress(it) }
        val candidate = detector.detect(windows, baseline).single()
        assertEquals(start, candidate.startedAt)
        assertEquals(start.plusSeconds(9 * 30L + 60), candidate.endedAt)
    }

    @Test
    fun bothConditionsRequired() {
        val lowRmssdOnly = (0 until 4).map { window(it, rmssd = 20.0, hr = 72.0) }
        val highHrOnly = (0 until 4).map { window(it, rmssd = 36.0, hr = 90.0) }
        assertEquals(emptyList<Any>(), detector.detect(lowRmssdOnly, baseline))
        assertEquals(emptyList<Any>(), detector.detect(highHrOnly, baseline))
    }

    @Test
    fun limitsAreStrict() {
        val atLimits = (0 until 4).map { window(it, rmssd = 34.0, hr = 73.0) }
        assertEquals(emptyList<Any>(), detector.detect(atLimits, baseline))
    }

    @Test
    fun invalidWindow_breaksRun() {
        val windows = listOf(stress(0), stress(1, valid = false), stress(2))
        assertEquals(emptyList<Any>(), detector.detect(windows, baseline))
    }

    @Test
    fun gapInWindows_breaksRun() {
        // Windows 0 and 2 are 60 s apart: window 1 is missing (no data).
        val windows = listOf(stress(0), stress(2))
        assertEquals(emptyList<Any>(), detector.detect(windows, baseline))
    }

    @Test
    fun twoEpisodes_sortedCandidates_anyInputOrder() {
        val windows = listOf(stress(0), stress(1), rest(2), rest(3), stress(4), stress(5), stress(6))
        val candidates = detector.detect(windows.reversed(), baseline)
        assertEquals(listOf(start, start.plusSeconds(4 * 30L)), candidates.map { it.startedAt })
    }

    @Test
    fun edaRise_raisesConfidence() {
        val windows = listOf(rest(0, eda = 2.0), stress(1, eda = 2.5), stress(2, eda = 2.6))
        assertEquals(detector.params.edaRiseConfidence, detector.detect(windows, baseline).single().confidence)
        val flat = listOf(rest(0, eda = 2.0), stress(1, eda = 2.05), stress(2, eda = 2.0))
        assertEquals(detector.params.baseConfidence, detector.detect(flat, baseline).single().confidence)
    }

    @Test
    fun customParams_threeWindowsRequired() {
        val strict = NaiveStressDetector(NaiveDetectorParams(minConsecutiveWindows = 3))
        assertEquals(emptyList<Any>(), strict.detect(listOf(stress(0), stress(1)), baseline))
        assertEquals(1, strict.detect(listOf(stress(0), stress(1), stress(2)), baseline).size)
    }

    @Test
    fun deterministic() {
        val windows = (0 until 40).map { if (it % 7 < 3) stress(it) else rest(it) }
        assertEquals(detector.detect(windows, baseline), NaiveStressDetector().detect(windows, baseline))
    }

    private fun rest(
        step: Int,
        eda: Double? = null,
    ) = window(step, rmssd = 40.0, hr = 70.0, eda = eda)

    private fun stress(
        step: Int,
        valid: Boolean = true,
        eda: Double? = null,
    ) = window(step, rmssd = 20.0, hr = 85.0, valid = valid, eda = eda)

    private fun window(
        step: Int,
        rmssd: Double,
        hr: Double,
        valid: Boolean = true,
        eda: Double? = null,
    ) = SensorWindow(
        windowStart = start.plusSeconds(step * 30L),
        rmssd = rmssd,
        meanHr = hr,
        edaLevel = eda,
        motion = 0.01,
        valid = valid,
    )
}
