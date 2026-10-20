package pl.thelpy.core.testing.jvm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.sqrt

class SyntheticSignalsTest {
    private val minutes = Duration::ofMinutes

    @Test
    fun sameSeed_sameSignal_differentSeed_differentSignal() {
        val a = syntheticSignal(minutes(5), seed = 1) { stress(minutes(1), minutes(2)) }
        val b = syntheticSignal(minutes(5), seed = 1) { stress(minutes(1), minutes(2)) }
        val c = syntheticSignal(minutes(5), seed = 2) { stress(minutes(1), minutes(2)) }

        assertEquals(a, b)
        assertNotEquals(a.ibi, c.ibi)
    }

    @Test
    fun restingIbi_isAroundBase_withTimestampsFromBeats() {
        val signal = syntheticSignal(minutes(10), seed = 3)

        val mean = signal.ibi.map { it.ms }.average()
        assertTrue(abs(mean - 800) < 10, "mean IBI $mean")
        assertTrue(signal.ibi.all { it.ms in 300..2000 && it.status == SyntheticSignalBuilder.IBI_STATUS_OK })
        assertTrue(signal.ibi.all { it.ts > signal.start && it.ts <= signal.end })
        signal.ibi.zipWithNext().forEach { (prev, next) ->
            assertEquals(next.ms.toLong(), Duration.between(prev.ts, next.ts).toMillis())
        }
        // ~75 bpm.
        assertTrue(signal.ibi.size in 700..800, "beats ${signal.ibi.size}")
    }

    @Test
    fun stressEpisode_shortensIbiAndLowersRmssd_raisesEda() {
        val signal = syntheticSignal(minutes(20), seed = 4) { stress(from = minutes(10), length = minutes(5)) }

        val rest = signal.ibi.inWindow(signal.start.plus(minutes(2)), signal.start.plus(minutes(8)))
        val stress = signal.ibi.inWindow(signal.start.plus(minutes(11)), signal.start.plus(minutes(14)))

        assertTrue(abs(stress.map { it.ms }.average() / rest.map { it.ms }.average() - 0.8) < 0.02)
        assertTrue(rmssd(stress) < rmssd(rest) * 0.5, "rmssd stress ${rmssd(stress)} rest ${rmssd(rest)}")
        val restEda =
            signal.eda
                .filter { it.ts < signal.start.plus(minutes(8)) }
                .map { it.value }
                .average()
        val stressEda =
            signal.eda
                .filter { it.ts >= signal.start.plus(minutes(11)) && it.ts < signal.start.plus(minutes(14)) }
                .map { it.value }
                .average()
        assertTrue(stressEda - restEda > 0.9)
    }

    @Test
    fun stressRamp_keepsBeatToBeatChangeBelow20Percent() {
        val signal = syntheticSignal(minutes(20), seed = 5) { stress(minutes(5), minutes(5), ibiDrop = 0.25) }

        signal.ibi.zipWithNext().forEach { (prev, next) ->
            assertTrue(abs(next.ms - prev.ms) <= prev.ms * 0.2, "jump ${prev.ms} → ${next.ms}")
        }
    }

    @Test
    fun motionPeriod_raisesVariance_onlyInside() {
        val signal = syntheticSignal(minutes(10), seed = 6) { motion(from = minutes(4), length = minutes(2)) }

        val inside =
            signal.motion.filter {
                it.ts >= signal.start.plus(minutes(4)) &&
                    it.ts < signal.start.plus(minutes(6))
            }
        val outside = signal.motion - inside.toSet()

        assertEquals(120, inside.size) // 4:00 inclusive .. 5:59, 1 s period
        assertTrue(inside.all { it.variance >= SyntheticSignalBuilder.DEFAULT_ACTIVE_VARIANCE })
        assertTrue(outside.all { it.variance < 0.1f })
        assertEquals(601, signal.motion.size)
    }

    @Test
    fun artefacts_areOutOfRange_everyNthBeat() {
        val signal = syntheticSignal(minutes(5), seed = 7) { artefacts(everyNth = 50) }

        val artefacts = signal.ibi.filter { it.ms == SyntheticSignalBuilder.DEFAULT_ARTEFACT_MS }
        assertEquals(signal.ibi.size / 50, artefacts.size)
        assertTrue(signal.ibi.filterIndexed { i, _ -> (i + 1) % 50 == 0 }.all { it.ms == 2500 })
    }

    @Test
    fun gap_hasNoSamples_andDoesNotShiftTheRest() {
        val withGap = syntheticSignal(minutes(10), seed = 8) { gap(from = minutes(3), length = minutes(2)) }
        val noGap = syntheticSignal(minutes(10), seed = 8)
        val gapStart = withGap.start.plus(minutes(3))
        val gapEnd = withGap.start.plus(minutes(5))

        listOf(withGap.ibi.map { it.ts }, withGap.eda.map { it.ts }, withGap.motion.map { it.ts }).forEach { ts ->
            assertTrue(ts.none { it >= gapStart && it < gapEnd })
        }
        assertEquals(noGap.eda.filter { it.ts < gapStart || it.ts >= gapEnd }, withGap.eda)
        assertEquals(noGap.ibi.filter { it.ts < gapStart || it.ts >= gapEnd }, withGap.ibi)
    }

    @Test
    fun invalidConfiguration_isRejected() {
        assertThrows<IllegalArgumentException> { syntheticSignal(Duration.ZERO) }
        assertThrows<IllegalArgumentException> { syntheticSignal(minutes(1)) { artefacts(everyNth = 0) } }
        assertThrows<IllegalArgumentException> {
            syntheticSignal(
                minutes(1),
            ) { stress(minutes(0), minutes(1), ibiDrop = 0.9) }
        }
    }

    private fun List<SyntheticIbiSample>.inWindow(
        from: Instant,
        to: Instant,
    ) = filter { it.ts >= from && it.ts < to }

    private fun rmssd(samples: List<SyntheticIbiSample>): Double {
        val diffs = samples.zipWithNext { a, b -> (b.ms - a.ms).toDouble() }
        return sqrt(diffs.sumOf { it * it } / diffs.size)
    }
}
