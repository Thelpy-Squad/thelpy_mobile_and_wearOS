package pl.thelpy.core.sensing

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.testing.jvm.SyntheticSignal
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.core.testing.jvm.edaSamples
import pl.thelpy.core.testing.jvm.ibiSamples
import pl.thelpy.core.testing.jvm.motionSamples
import pl.thelpy.core.testing.jvm.syntheticSignal
import java.time.Duration
import java.time.Instant
import kotlin.math.sqrt

class SignalPipelineTest {
    private val pipeline = SignalPipeline()
    private val start: Instant = TestClock.DEFAULT_INSTANT

    @Test
    fun rmssd_knownSeries_matchesHandComputedValue() {
        // Diffs 10, -20, 15, -10 → sqrt((100 + 400 + 225 + 100) / 4) = sqrt(206.25).
        val beats = beatsOf(800, 810, 790, 805, 795)
        val window = pipeline.windows(beats, emptyList(), restMotion(), start, start.plusSeconds(60)).single()
        assertEquals(sqrt(206.25), checkNotNull(window.rmssd), 1e-9)
        assertEquals(60_000.0 * 5 / (800 + 810 + 790 + 805 + 795), checkNotNull(window.meanHr), 1e-9)
    }

    @Test
    fun rmssd_syntheticRest_within1msOfReference() {
        val signal = syntheticSignal(Duration.ofMinutes(10), seed = 11)
        val windows = windowsOf(signal)
        assertTrue(windows.size >= 18)
        windows.forEach { window ->
            val reference = referenceRmssd(msInWindow(signal.ibiSamples(), window.windowStart))
            assertEquals(reference, checkNotNull(window.rmssd), 1.0)
            assertTrue(window.valid, "rest window ${window.windowStart} should be valid")
        }
    }

    @Test
    fun outOfRangeArtefacts_removed_rmssdWithin1msOfReferenceOnCleanSeries() {
        val signal = syntheticSignal(Duration.ofMinutes(10), seed = 5) { artefacts(everyNth = 40) }
        val ibi = signal.ibiSamples()
        assertTrue(ibi.any { it.ms == 2500 })

        val cleaned = pipeline.clean(ibi)
        assertTrue(cleaned.none { it.ms == 2500 })
        assertEquals(ibi.count { it.ms != 2500 }, cleaned.size)

        windowsOf(signal).forEach { window ->
            val reference = referenceRmssd(msInWindow(ibi, window.windowStart).filter { it in 300..2000 })
            assertEquals(reference, checkNotNull(window.rmssd), 1.0)
            assertTrue(window.valid)
        }
    }

    @Test
    fun jumpOver20Percent_removed() {
        val beats = beatsOf(800, 805, 1200, 800, 795, 400, 810, 800)
        assertEquals(listOf(800, 805, 800, 795, 810, 800), pipeline.clean(beats).map { it.ms })
    }

    @Test
    fun jumpOfExactly20Percent_kept() {
        assertEquals(listOf(800, 960), pipeline.clean(beatsOf(800, 960)).map { it.ms })
    }

    @Test
    fun rejectedBeat_doesNotBecomeReference() {
        // 1000 is rejected (+25% vs 800); 1150 is compared with 800, not with 1000.
        assertEquals(listOf(800), pipeline.clean(beatsOf(800, 1000, 1150)).map { it.ms })
    }

    @Test
    fun outOfRangeValues_removed() {
        val beats = beatsOf(800, 299, 2001, 805)
        assertEquals(listOf(800, 805), pipeline.clean(beats).map { it.ms })
        assertEquals(listOf(300), pipeline.clean(beatsOf(300)).map { it.ms })
        assertEquals(listOf(2000), pipeline.clean(beatsOf(2000)).map { it.ms })
    }

    @Test
    fun watchStatusNotOk_removed() {
        val beats = beatsOf(800, 805, 810).mapIndexed { i, beat -> if (i == 1) beat.copy(status = 1) else beat }
        assertEquals(listOf(800, 810), pipeline.clean(beats).map { it.ms })
    }

    @Test
    fun wrongFirstReference_recoversAfterConsecutiveRejections() {
        // 400 is in range but wrong; the next 5 beats are rejected, the 6th re-anchors.
        val beats = beatsOf(400, 800, 801, 802, 803, 804, 805, 806)
        assertEquals(listOf(400, 805, 806), pipeline.clean(beats).map { it.ms })
    }

    @Test
    fun referenceTimeout_afterGap_acceptsNewLevel() {
        val before = beatsOf(800, 800)
        val after = beatsOf(1100, 1100, startAt = before.last().ts.plusSeconds(20))
        assertEquals(listOf(800, 800, 1100, 1100), pipeline.clean(before + after).map { it.ms })
    }

    @Test
    fun unsortedInput_sortedBeforeCleaning() {
        val beats = beatsOf(800, 805, 1200, 810)
        assertEquals(listOf(800, 805, 810), pipeline.clean(beats.reversed()).map { it.ms })
    }

    @Test
    fun motion_invalidatesOverlappingWindows_only() {
        val signal =
            syntheticSignal(Duration.ofMinutes(10), seed = 3) {
                motion(from = Duration.ofMinutes(4), length = Duration.ofMinutes(2))
            }
        val windows = windowsOf(signal)
        val motionStart = start.plus(Duration.ofMinutes(4))
        val motionEnd = start.plus(Duration.ofMinutes(6))
        windows.forEach { window ->
            val end = window.windowStart.plusSeconds(60)
            val overlaps = window.windowStart < motionEnd && end > motionStart
            assertEquals(!overlaps, window.valid, "window ${window.windowStart}")
            assertEquals(overlaps, checkNotNull(window.motion) > pipeline.params.motionThreshold)
        }
        assertTrue(windows.any { !it.valid })
    }

    @Test
    fun windowMotion_is90thPercentile_soAFewSharpSecondsDoNotRejectTheMinute() {
        // D-093: 60 one-second values; 6 sharp seconds (10 %) stay above the 90th percentile, 7 do not.
        val beats = beatsFor(Duration.ofSeconds(60))

        fun motionWithSharpSeconds(sharp: Int) =
            (0L until 60L).map { MotionSample(start.plusSeconds(it), if (it < sharp) 50f else 0.01f) }

        val sixSharp =
            pipeline.windows(beats, emptyList(), motionWithSharpSeconds(6), start, start.plusSeconds(60)).single()
        val sevenSharp =
            pipeline.windows(beats, emptyList(), motionWithSharpSeconds(7), start, start.plusSeconds(60)).single()

        assertEquals(0.01, checkNotNull(sixSharp.motion), 1e-6)
        assertTrue(sixSharp.valid)
        assertEquals(50.0, checkNotNull(sevenSharp.motion), 1e-6)
        assertFalse(sevenSharp.valid)
    }

    @Test
    fun noMotionData_windowInvalid() {
        val beats = beatsFor(Duration.ofSeconds(60))
        val window = pipeline.windows(beats, emptyList(), emptyList(), start, start.plusSeconds(60)).single()
        assertNull(window.motion)
        assertFalse(window.valid)
    }

    @Test
    fun lowCoverage_windowInvalid() {
        // 40 s gap at 95–135 s: [90 s, 150 s) keeps about 20 s of beats (a third), below the 50 % minimum (D-094);
        // [60 s, 120 s) keeps about 35 s and [120 s, 180 s) about 45 s, both above it.
        val signal =
            syntheticSignal(Duration.ofMinutes(5), seed = 9) {
                gap(from = Duration.ofSeconds(95), length = Duration.ofSeconds(40))
            }
        val windows = windowsOf(signal)
        val gapped = windows.filter { it.windowStart == start.plusSeconds(90) }
        assertEquals(1, gapped.size)
        gapped.forEach { assertFalse(it.valid) }
        assertTrue(windows.filter { it !in gapped }.all { it.valid })
    }

    @Test
    fun windows_60sLong_every30s_alignedToStepGrid() {
        val offset = start.plusMillis(12_345)
        val beats = beatsFor(Duration.ofMinutes(3), startAt = offset)
        val windows = pipeline.windows(beats, emptyList(), restMotion(from = offset, minutes = 3))
        val starts = windows.map { Duration.between(start, it.windowStart).seconds }
        assertEquals(listOf(0L, 30L, 60L, 90L, 120L), starts)
    }

    @Test
    fun windowsWithoutBeats_skipped() {
        val first = beatsFor(Duration.ofSeconds(60))
        val second = beatsFor(Duration.ofSeconds(60), startAt = start.plus(Duration.ofMinutes(10)))
        val windows =
            pipeline.windows(
                first + second,
                emptyList(),
                restMotion(minutes = 11),
                start,
                start.plus(Duration.ofMinutes(11)),
            )
        assertTrue(windows.none { it.windowStart > start.plusSeconds(60) && it.windowStart < start.plusSeconds(540) })
    }

    @Test
    fun edaMedian_motionMax_perWindow() {
        val beats = beatsFor(Duration.ofSeconds(60))
        val eda = listOf(3f, 1f, 2f, 10f).mapIndexed { i, v -> EdaSample(start.plusSeconds(i * 10L), v) }
        val motion = listOf(0.1f, 0.3f, 0.2f).mapIndexed { i, v -> MotionSample(start.plusSeconds(i * 10L), v) }
        val window = pipeline.windows(beats, eda, motion, start, start.plusSeconds(60)).single()
        assertEquals(2.5, checkNotNull(window.edaLevel), 1e-6)
        assertEquals(0.3, checkNotNull(window.motion), 1e-6)
        assertTrue(window.valid)
        val noEda = pipeline.windows(beats, emptyList(), motion, start, start.plusSeconds(60)).single()
        assertNull(noEda.edaLevel)
    }

    @Test
    fun chunkedProcessing_equalsWholeProcessing() {
        val signal =
            syntheticSignal(Duration.ofMinutes(20), seed = 21) {
                stress(from = Duration.ofMinutes(5), length = Duration.ofMinutes(5))
                artefacts(everyNth = 60)
            }
        val whole = windowsOf(signal)
        val ibi = signal.ibiSamples()
        val eda = signal.edaSamples()
        val motion = signal.motionSamples()
        val split = start.plus(Duration.ofMinutes(10))
        val firstChunk = pipeline.windows(ibi, eda, motion, start, split)
        // The second chunk gets one window of history as the cleaning reference.
        val history = split.minusSeconds(60)
        val secondChunk =
            pipeline.windows(
                ibi.filter { it.ts >= history },
                eda.filter { it.ts >= history },
                motion.filter { it.ts >= history },
                split,
                signal.end.plusMillis(1),
            )
        assertEquals(whole.filter { !it.windowStart.plusSeconds(60).isAfter(split) }, firstChunk)
        assertEquals(whole.filter { !it.windowStart.isBefore(split) }, secondChunk)
    }

    @Test
    fun deterministic_sameInputSameOutput() {
        val signal =
            syntheticSignal(Duration.ofMinutes(15), seed = 42) { stress(Duration.ofMinutes(5), Duration.ofMinutes(4)) }
        val whole = windowsOf(signal)
        assertEquals(whole, windowsOf(signal))
        // The range-less overload stops at the last beat, so it may miss the final window.
        val overload = SignalPipeline().windows(signal.ibiSamples(), signal.edaSamples(), signal.motionSamples())
        assertTrue(overload.size >= whole.size - 1)
        assertEquals(whole.take(overload.size), overload)
    }

    @Test
    fun stressEpisode_lowersRmssd_raisesHeartRate() {
        val signal =
            syntheticSignal(Duration.ofMinutes(15), seed = 8) { stress(Duration.ofMinutes(6), Duration.ofMinutes(5)) }
        val windows = windowsOf(signal)
        val rest = windows.filter { it.windowStart < start.plus(Duration.ofMinutes(5)) }
        val stress =
            windows.filter {
                it.windowStart >= start.plusSeconds(390) &&
                    it.windowStart <= start.plusSeconds(570)
            }
        assertTrue(stress.isNotEmpty())
        val restRmssd = rest.mapNotNull { it.rmssd }.average()
        val restHr = rest.mapNotNull { it.meanHr }.average()
        stress.forEach { window ->
            assertTrue(window.valid)
            assertTrue(checkNotNull(window.rmssd) < restRmssd * 0.6, "rmssd ${window.rmssd} vs $restRmssd")
            assertTrue(checkNotNull(window.meanHr) > restHr * 1.15, "hr ${window.meanHr} vs $restHr")
            assertTrue(checkNotNull(window.edaLevel) > rest.mapNotNull { it.edaLevel }.average())
        }
    }

    private fun windowsOf(signal: SyntheticSignal): List<SensorWindow> =
        pipeline.windows(
            signal.ibiSamples(),
            signal.edaSamples(),
            signal.motionSamples(),
            signal.start,
            signal.end.plusMillis(1),
        )

    /** Textbook RMSSD: sqrt(mean((x[i+1] − x[i])²)). */
    private fun referenceRmssd(series: List<Int>): Double {
        val diffs = series.zipWithNext { a, b -> (b - a).toDouble() }
        return sqrt(diffs.sumOf { it * it } / diffs.size)
    }

    private fun msInWindow(
        ibi: List<IbiSample>,
        windowStart: Instant,
    ): List<Int> = ibi.filter { it.ts >= windowStart && it.ts < windowStart.plusSeconds(60) }.map { it.ms }

    private fun beatsOf(
        vararg ms: Int,
        startAt: Instant = start,
    ): List<IbiSample> {
        var ts = startAt
        return ms.map { value ->
            ts = ts.plusMillis(value.toLong())
            IbiSample(ts, value, IbiCleaner.IBI_STATUS_OK)
        }
    }

    /** Constant 800 ms beats (75 bpm) whose timestamps stay strictly inside `[startAt, startAt + length)`. */
    private fun beatsFor(
        length: Duration,
        startAt: Instant = start,
    ): List<IbiSample> {
        val count = ((length.toMillis() - 1) / BEAT_MS).toInt()
        return beatsOf(*IntArray(count) { BEAT_MS }, startAt = startAt)
    }

    private fun restMotion(
        from: Instant = start,
        minutes: Int = 1,
    ): List<MotionSample> = (0 until minutes * 60).map { MotionSample(from.plusSeconds(it.toLong()), 0.01f) }

    private companion object {
        const val BEAT_MS = 800
    }
}
