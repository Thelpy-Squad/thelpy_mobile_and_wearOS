package pl.thelpy.wear.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.wear.batch.MotionReducer
import java.time.Duration
import java.time.Instant

/**
 * W-009 sim signals: IBI about 800 ms with noise, slowly drifting EDA, accelerometer noise with walking periods, a
 * stress-like episode (IBI −20 %) about every 2 hours; deterministic for a seed.
 */
internal class SimSignalsTest {
    private val origin = Instant.parse("2026-03-02T08:00:00Z")

    /** Summary of a stretch of signal, gathered minute by minute (memory stays small over hours). */
    private class Stats {
        val ibis = mutableListOf<Int>()
        val eda = mutableListOf<Float>()
        val motion = mutableListOf<Float>()
        var hrPoints = 0
        var maxIbisPerPoint = 0
    }

    private fun stats(
        signals: SimSignals,
        from: Instant,
        until: Instant,
    ): Stats {
        val stats = Stats()
        var cursor = signals.cursor
        while (cursor.isBefore(until)) {
            cursor = minOf(cursor.plus(Duration.ofMinutes(1)), until)
            val readings = signals.readingsUntil(cursor).filter { !it.ts.isBefore(from) }
            readings.filterIsInstance<HrReading>().forEach {
                stats.hrPoints++
                stats.ibis += it.ibiMs
                stats.maxIbisPerPoint = maxOf(stats.maxIbisPerPoint, it.ibiMs.size)
                assertEquals(it.ibiMs.size, it.ibiStatus.size)
                // Arousal test (spec §2.7): a valid heart rate, so the sim watch counts as on the wrist.
                assertEquals(1, it.hrStatus)
                assertTrue("bpm ${it.bpm}", (it.bpm ?: 0) in MIN_SIM_BPM..MAX_SIM_BPM)
            }
            stats.eda += readings.filterIsInstance<EdaReading>().map { it.value }
            stats.motion += MotionReducer.reduce(readings.filterIsInstance<AccelReading>()).map { it.variance }
        }
        return stats
    }

    private fun episodes(
        signals: SimSignals,
        kind: SimEpisodeKind,
    ): List<SimEpisode> = signals.episodes(origin.plus(Duration.ofHours(6))).filter { it.kind == kind }

    @Test
    fun sameSeedSameSignalsOtherSeedOtherSignals() {
        val until = origin.plus(Duration.ofMinutes(3))

        val first = SimSignals(seed = 27, origin = origin).readingsUntil(until)
        val again = SimSignals(seed = 27, origin = origin).readingsUntil(until)
        val other = SimSignals(seed = 28, origin = origin).readingsUntil(until)

        assertEquals(first, again)
        assertNotEquals(first, other)
    }

    @Test
    fun readingsComeInSmallStepsInTimeOrderAtTheTrackerRates() {
        val signals = SimSignals(seed = 27, origin = origin)

        val readings = (1..60).flatMap { signals.readingsUntil(origin.plusSeconds(it.toLong())) }

        assertEquals(readings.sortedBy { it.ts }, readings)
        assertEquals(59, readings.count { it is HrReading })
        assertEquals(60, readings.count { it is EdaReading })
        assertEquals(60 * 25, readings.count { it is AccelReading })
        assertTrue(readings.all { !it.ts.isBefore(origin) && it.ts.isBefore(origin.plusSeconds(60)) })
    }

    @Test
    fun restingHeartIsAbout800MsWithNoiseAndAtMostFourIntervalsPerPoint() {
        val signals = SimSignals(seed = 27, origin = origin)

        val rest = stats(signals, origin, origin.plus(Duration.ofMinutes(10)))

        val mean = rest.ibis.average()
        val sd = kotlin.math.sqrt(rest.ibis.sumOf { (it - mean) * (it - mean) } / rest.ibis.size)
        assertTrue("mean $mean", mean in 780.0..820.0)
        assertTrue("sd $sd", sd in 15.0..40.0)
        assertTrue(rest.maxIbisPerPoint in 1..4)
        // About 75 beats per minute.
        assertTrue("${rest.ibis.size}", rest.ibis.size in 700..800)
    }

    @Test
    fun aStressLikeEpisodeComesAboutEveryTwoHoursAndNeverDuringAWalk() {
        val signals = SimSignals(seed = 27, origin = origin)
        val stress = episodes(signals, SimEpisodeKind.STRESS)
        val walks = episodes(signals, SimEpisodeKind.WALK)

        assertEquals(3, stress.size)
        stress.zipWithNext { a, b -> Duration.between(a.start, b.start).toMinutes() }.forEach { gap ->
            assertTrue("gap $gap min", gap in 100..140)
        }
        assertEquals(6, walks.size)
        stress.forEach { s -> assertTrue(walks.none { w -> w.start.isBefore(s.end) && s.start.isBefore(w.end) }) }
    }

    @Test
    fun stressLowersTheIntervalsByAboutTwentyPercentAndRaisesEda() {
        val signals = SimSignals(seed = 27, origin = origin)
        val episode = episodes(signals, SimEpisodeKind.STRESS).first()

        val before = stats(signals, episode.start.minus(Duration.ofMinutes(8)), episode.start)
        val during = stats(signals, episode.start.plus(SimSignals.RAMP), episode.end.minus(SimSignals.RAMP))

        val ratio = during.ibis.average() / before.ibis.average()
        assertTrue("ratio $ratio", ratio in 0.77..0.83)
        val rise = during.eda.average() - before.eda.average()
        assertTrue("EDA rise $rise", rise in 0.4..0.8)
        // At rest during stress: the phone's windows stay valid (motion below its 0.5 threshold).
        assertTrue(during.motion.all { it < 0.05f })
    }

    @Test
    fun walkingMovesTheWristRestDoesNot() {
        val signals = SimSignals(seed = 27, origin = origin)
        val walk = episodes(signals, SimEpisodeKind.WALK).first()

        val rest = stats(signals, origin, walk.start.minus(Duration.ofMinutes(1)))
        val walking = stats(signals, walk.start.plus(SimSignals.RAMP), walk.end.minus(SimSignals.RAMP))

        assertTrue(rest.motion.all { it < 0.05f })
        assertTrue(walking.motion.all { it > 0.5f })
        assertTrue(walking.ibis.average() < rest.ibis.average() * 0.8)
    }

    @Test
    fun edaDriftsSlowlyAroundItsRestLevel() {
        val signals = SimSignals(seed = 27, origin = origin)
        val firstStress = episodes(signals, SimEpisodeKind.STRESS).first()

        val rest = stats(signals, origin, firstStress.start)

        assertTrue(rest.eda.all { it in 1.5f..2.5f })
        val perSecondSteps = rest.eda.zipWithNext { a, b -> kotlin.math.abs(b - a) }
        assertTrue("step ${perSecondSteps.max()}", perSecondSteps.max() < 0.1f)
        assertTrue(rest.eda.max() - rest.eda.min() > 0.02f)
    }

    @Test
    fun skippingProducesNothingForTheGap() {
        val signals = SimSignals(seed = 27, origin = origin)
        signals.readingsUntil(origin.plusSeconds(10))

        signals.skipTo(origin.plus(Duration.ofHours(1)))
        val after = signals.readingsUntil(origin.plus(Duration.ofHours(1)).plusSeconds(5))

        assertTrue(after.isNotEmpty())
        assertTrue(after.all { !it.ts.isBefore(origin.plus(Duration.ofHours(1))) })
    }
}

/** Plausible heart rates of the simulated IBIs (300–2000 ms, so 30–200 bpm). */
private const val MIN_SIM_BPM = 30
private const val MAX_SIM_BPM = 200
