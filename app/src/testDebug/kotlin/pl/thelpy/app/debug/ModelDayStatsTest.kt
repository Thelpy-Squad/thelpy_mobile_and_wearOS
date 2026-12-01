package pl.thelpy.app.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.app.debug.model.modelVerdict
import pl.thelpy.app.debug.model.warsaw
import pl.thelpy.core.model.ModelVerdict
import java.time.Instant
import java.time.LocalDate

/**
 * The "Model" counts (spec §2.6, §2.7): on-wrist steps only, today by the Warsaw date of each time, and for every raw
 * signal the later stages that kept it.
 */
class ModelDayStatsTest {
    private val today = LocalDate.of(2026, 3, 5)

    /** [count] fired steps every 30 s from [start], each with the probability [probability]. */
    private fun firedRun(
        start: Instant,
        count: Int,
        probability: Double,
    ): List<ModelVerdict> =
        (0 until count).map {
            modelVerdict(start.plusSeconds(STEP_SECONDS * it), fired = true).copy(probability = probability)
        }

    @Test
    fun offWristStepsAreCountedButNeverScoredOrFiring() {
        val verdicts =
            listOf(
                modelVerdict(warsaw(2026, 3, 5, 10, 0, 0), fired = true),
                modelVerdict(warsaw(2026, 3, 5, 10, 0, 30), fired = true, onWrist = false),
                modelVerdict(warsaw(2026, 3, 5, 10, 1, 0), fired = true),
                modelVerdict(warsaw(2026, 3, 5, 10, 1, 30), onWrist = false),
                modelVerdict(warsaw(2026, 3, 5, 10, 2, 0), worn = false),
            )

        val stats = modelDayStats(verdicts, today)

        assertEquals(5, stats.verdictsToday)
        assertEquals(2, stats.scoredSteps)
        assertEquals(2, stats.offWristSteps)
        assertEquals(2 * STEP_SECONDS / SECONDS_PER_HOUR, stats.offWristHours, TOLERANCE)
        assertEquals(2, stats.firedSteps.count)
        // The off-wrist fired step is a gap: the two on-wrist fired steps are two separate raw signals.
        assertEquals(2, stats.raw.count)
        assertEquals(2, stats.recentSignals.size)
        assertEquals(120.0, requireNotNull(stats.raw.perHour), TOLERANCE)
    }

    @Test
    fun ratesAreNullWithoutScoredSteps() {
        val stats = modelDayStats(listOf(modelVerdict(warsaw(2026, 3, 5, 10, 0), onWrist = false)), today)

        assertEquals(0, stats.scoredSteps)
        assertEquals(1, stats.offWristSteps)
        assertNull(stats.firedSteps.perHour)
        assertNull(stats.raw.perHour)
        assertNull(stats.persistence.perHour)
        assertNull(stats.mutePersistence.perHour)
        assertNull(stats.mutePersistenceCooldown.perHour)
    }

    @Test
    fun todayIsTheWarsawDateAndTheHourBeforeMidnightStillFeedsPersistence() {
        // 23:59:30 is yesterday's: it is in the pipeline, not in today's counts. With it, the run reaches three fired
        // steps at 00:00:30, so that persistence alert is today's, while its raw signal is yesterday's.
        val verdicts =
            listOf(
                modelVerdict(warsaw(2026, 3, 4, 23, 59, 30), fired = true),
                modelVerdict(warsaw(2026, 3, 5, 0, 0, 0), fired = true),
                modelVerdict(warsaw(2026, 3, 5, 0, 0, 30), fired = true),
                modelVerdict(warsaw(2026, 3, 5, 0, 1, 0), fired = true),
            )

        val stats = modelDayStats(verdicts, today)

        assertEquals(3, stats.verdictsToday)
        assertEquals(3, stats.scoredSteps)
        assertEquals(3, stats.firedSteps.count)
        assertEquals(0, stats.raw.count)
        assertEquals(1, stats.persistence.count)
        assertEquals(40.0, requireNotNull(stats.persistence.perHour), TOLERANCE)
        assertEquals(emptyList<ModelSignal>(), stats.recentSignals)
    }

    @Test
    fun aSingleFiredStepIsDroppedByPersistenceWhileARunKeepsItsSignal() {
        val verdicts =
            listOf(modelVerdict(warsaw(2026, 3, 5, 10, 0), fired = true).copy(probability = 0.8)) +
                firedRun(warsaw(2026, 3, 5, 10, 10), count = 4, probability = 0.7)

        val stats = modelDayStats(verdicts, today)

        assertEquals(
            listOf(
                ModelSignal(
                    t = warsaw(2026, 3, 5, 10, 10),
                    probability = 0.7,
                    persistence = true,
                    mutePersistence = true,
                    mutePersistenceCooldown = true,
                ),
                ModelSignal(
                    t = warsaw(2026, 3, 5, 10, 0),
                    probability = 0.8,
                    persistence = false,
                    mutePersistence = false,
                    mutePersistenceCooldown = false,
                ),
            ),
            stats.recentSignals,
        )
    }

    @Test
    fun aSignalWithAHighMotionStepBeforeItIsMutedForPersistenceOnly() {
        // A step with motion above the threshold mutes the ten minutes after it: the run is kept by persistence only.
        val verdicts =
            listOf(modelVerdict(warsaw(2026, 3, 5, 10, 18), motion = 11.0)) +
                firedRun(warsaw(2026, 3, 5, 10, 20), count = 4, probability = 0.7)

        val stats = modelDayStats(verdicts, today)

        assertEquals(
            listOf(
                ModelSignal(
                    t = warsaw(2026, 3, 5, 10, 20),
                    probability = 0.7,
                    persistence = true,
                    mutePersistence = false,
                    mutePersistenceCooldown = false,
                ),
            ),
            stats.recentSignals,
        )
        assertEquals(0, stats.mutePersistence.count)
    }

    @Test
    fun aMuteMovesTheAlertButTheSignalStillBelongsToItsStart() {
        // Mute covers 10:05 to 10:09:30 of the run, so its persistence alert moves to 10:11:00. That alert belongs to the
        // raw signal at 10:05, which is therefore kept by the mute stage too.
        val verdicts =
            listOf(modelVerdict(warsaw(2026, 3, 5, 10, 0), motion = 11.0)) +
                firedRun(warsaw(2026, 3, 5, 10, 5), count = 20, probability = 0.66)

        val stats = modelDayStats(verdicts, today)

        assertEquals(1, stats.mutePersistence.count)
        assertEquals(
            listOf(
                ModelSignal(
                    t = warsaw(2026, 3, 5, 10, 5),
                    probability = 0.66,
                    persistence = true,
                    mutePersistence = true,
                    mutePersistenceCooldown = true,
                ),
            ),
            stats.recentSignals,
        )
    }

    @Test
    fun cooldownDropsASignalWithinHalfAnHourOfTheLastKeptOne() {
        val verdicts =
            firedRun(warsaw(2026, 3, 5, 10, 0), count = 4, probability = 0.9) +
                firedRun(warsaw(2026, 3, 5, 10, 20), count = 4, probability = 0.7)

        val stats = modelDayStats(verdicts, today)

        assertEquals(2, stats.mutePersistence.count)
        assertEquals(1, stats.mutePersistenceCooldown.count)
        assertEquals(
            listOf(
                ModelSignal(
                    t = warsaw(2026, 3, 5, 10, 20),
                    probability = 0.7,
                    persistence = true,
                    mutePersistence = true,
                    mutePersistenceCooldown = false,
                ),
                ModelSignal(
                    t = warsaw(2026, 3, 5, 10, 0),
                    probability = 0.9,
                    persistence = true,
                    mutePersistence = true,
                    mutePersistenceCooldown = true,
                ),
            ),
            stats.recentSignals,
        )
    }

    @Test
    fun theLatestTwentyRawSignalsAreListedNewestFirst() {
        // Twenty-five isolated fired steps, half an hour apart, from 01:00 to 13:00.
        val verdicts =
            (0 until 25).map {
                modelVerdict(
                    warsaw(2026, 3, 5, 1, 0).plusSeconds(HALF_HOUR_SECONDS * it),
                    fired = true,
                )
            }

        val stats = modelDayStats(verdicts, today)

        assertEquals(25, stats.raw.count)
        assertEquals(MAX_RECENT_SIGNALS, stats.recentSignals.size)
        assertEquals(warsaw(2026, 3, 5, 13, 0), stats.recentSignals.first().t)
        assertEquals(warsaw(2026, 3, 5, 3, 30), stats.recentSignals.last().t)
    }

    private companion object {
        const val STEP_SECONDS = 30L
        const val HALF_HOUR_SECONDS = 1_800L
        const val SECONDS_PER_HOUR = 3_600.0
        const val TOLERANCE = 1e-9
    }
}
