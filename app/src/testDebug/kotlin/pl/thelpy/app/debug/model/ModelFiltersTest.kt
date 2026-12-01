package pl.thelpy.app.debug.model

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.app.debug.model.ModelFilters.COOLDOWN_MS
import pl.thelpy.app.debug.model.ModelFilters.MUTE_MS
import pl.thelpy.app.debug.model.ModelFilters.STEP_MS

class ModelFiltersTest {
    /** A verdict at [tMs]; the probability is set the way the watch reports it (none when not worn). */
    private fun step(
        tMs: Long,
        fired: Boolean = false,
        worn: Boolean = true,
        motion: Double? = null,
    ): FilterStep =
        FilterStep(
            tMs = tMs,
            fired = fired,
            worn = worn,
            probability = if (worn) 0.5 else null,
            motion = motion,
        )

    /** Verdicts on the 30 s grid from 0: F fired, _ worn and not fired, x not worn; a dot is a missing step. */
    private fun grid(pattern: String): List<FilterStep> =
        pattern
            .withIndex()
            .filter { it.value != '.' }
            .map { (index, code) -> step(index * STEP_MS, fired = code == 'F', worn = code != 'x') }

    private fun fired(steps: List<FilterStep>): BooleanArray = BooleanArray(steps.size) { steps[it].fired }

    private fun mutedAlerts(steps: List<FilterStep>): List<Long> =
        ModelFilters.alerts(steps, FilterSwitches(mute = true, persistence = false, cooldown = false))

    @Test
    fun muteWindowIsOpenAtTenMinutesBeforeTheStep() {
        // High motion exactly MUTE_MS before the fired step lies outside (t - 10 min, t], so the alert stays.
        val steps = listOf(step(0, motion = 11.0), step(MUTE_MS, fired = true))

        assertEquals(listOf(MUTE_MS), mutedAlerts(steps))
    }

    @Test
    fun highMotionThirtySecondsInsideTheWindowMutes() {
        val steps = listOf(step(STEP_MS, motion = 11.0), step(MUTE_MS, fired = true))

        assertEquals(emptyList<Long>(), mutedAlerts(steps))
    }

    @Test
    fun motionExactlyTenIsNotHigh() {
        assertEquals(listOf(0L), mutedAlerts(listOf(step(0, fired = true, motion = 10.0))))
    }

    @Test
    fun motionJustAboveTenMutes() {
        assertEquals(emptyList<Long>(), mutedAlerts(listOf(step(0, fired = true, motion = 10.0001))))
    }

    @Test
    fun highMotionOnAStepThatIsNotWornStillMutes() {
        val steps = listOf(step(0, worn = false, motion = 11.0), step(STEP_MS, fired = true))

        assertEquals(emptyList<Long>(), mutedAlerts(steps))
    }

    @Test
    fun persistenceFiresWhenThreeOfTheLastFourGridStepsFired_andAGapCountsAsNotFired() {
        // Persistence also fires the not-fired step inside the run ("_", index 3): three of the last four grid steps.
        val run = grid("FFF_F")
        assertEquals(listOf(false, false, true, true, true), ModelFilters.persistence(run, fired(run)).toList())

        // The missing step at 60 s still lies in the window of the step at 90 s: 0, 30 and 90 s fired.
        val gap = grid("FF.F")
        assertEquals(listOf(false, false, true), ModelFilters.persistence(gap, fired(gap)).toList())

        // Two fired steps four grid steps apart do not reach three in any window.
        val sparse = grid("FF..F")
        assertEquals(listOf(false, false, false), ModelFilters.persistence(sparse, fired(sparse)).toList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun persistenceRejectsAStepOffTheGrid() {
        val steps = listOf(step(0, fired = true), step(45_000, fired = true))

        ModelFilters.persistence(steps, fired(steps))
    }

    @Test
    fun risingEdgeIsTheFirstStepOfEachRun() {
        val steps = grid("FFF_FF")

        assertEquals(listOf(0L, 4 * STEP_MS), ModelFilters.risingEdges(steps, fired(steps)))
    }

    @Test
    fun aGapOfThirtySecondsKeepsARunAndAGapOfSixtySecondsBreaksIt() {
        val continuous = listOf(step(0, fired = true), step(STEP_MS, fired = true))
        val broken = listOf(step(0, fired = true), step(STEP_MS, fired = true), step(3 * STEP_MS, fired = true))

        assertEquals(listOf(0L), ModelFilters.risingEdges(continuous, fired(continuous)))
        assertEquals(listOf(0L, 3 * STEP_MS), ModelFilters.risingEdges(broken, fired(broken)))
    }

    @Test
    fun cooldownKeepsAnAlertExactlyThirtyMinutesAfterTheLastKeptOne() {
        assertEquals(listOf(0L, COOLDOWN_MS), ModelFilters.cooldown(listOf(0L, COOLDOWN_MS)))
    }

    @Test
    fun cooldownDropsAnAlertJustUnderThirtyMinutes() {
        assertEquals(listOf(0L), ModelFilters.cooldown(listOf(0L, COOLDOWN_MS - 1)))
    }

    @Test
    fun cooldownMeasuresFromTheLastKeptAlertNotFromTheLastOne() {
        val alerts = listOf(0L, 1_770_000L, 3_600_000L, 5_370_000L, 7_200_000L)

        assertEquals(listOf(0L, 3_600_000L, 7_200_000L), ModelFilters.cooldown(alerts))
    }

    @Test
    fun normalizeSortsByTimeAndKeepsTheFirstOfEqualTimes() {
        val steps = listOf(step(60_000, fired = true), step(0), step(60_000, fired = false))

        val normalized = ModelFilters.normalize(steps)

        assertEquals(listOf(0L, 60_000L), normalized.map { it.tMs })
        assertEquals(true, normalized[1].fired)
    }

    @Test
    fun emptyInputGivesNoAlertsAndZeroCounts() {
        val stages = ModelFilters.stages(emptyList())

        assertEquals(FilterStages(0, 0, emptyList(), emptyList(), emptyList(), emptyList()), stages)
        for (mute in listOf(false, true)) {
            for (persistence in listOf(false, true)) {
                for (cooldown in listOf(false, true)) {
                    val switches = FilterSwitches(mute, persistence, cooldown)
                    assertEquals(emptyList<Long>(), ModelFilters.alerts(emptyList(), switches))
                }
            }
        }
    }

    @Test
    fun allSwitchesOffGiveTheRawEdges() {
        val steps = grid("FFF_FFxF")

        val alerts = ModelFilters.alerts(steps, FilterSwitches(mute = false, persistence = false, cooldown = false))

        assertEquals(ModelFilters.stages(steps).raw, alerts)
    }

    @Test
    fun allSwitchesOnGiveTheLastStage() {
        val steps = grid("FFF_FFFxFF")

        val alerts = ModelFilters.alerts(steps, FilterSwitches(mute = true, persistence = true, cooldown = true))

        assertEquals(ModelFilters.stages(steps).mutePersistenceCooldown, alerts)
    }
}
