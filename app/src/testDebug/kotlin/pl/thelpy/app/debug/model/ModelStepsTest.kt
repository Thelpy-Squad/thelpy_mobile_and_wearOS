package pl.thelpy.app.debug.model

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The on-wrist restriction of the filter input (spec §2.7): an off-wrist verdict is a gap for every filter stage and
 * for every count, so it never fires, never mutes and breaks a run.
 */
class ModelStepsTest {
    private val start = warsaw(2026, 11, 10, 12, 0)

    private fun at(seconds: Long) = start.plusSeconds(seconds)

    @Test
    fun onWristStepsDropOffWristVerdictsAndKeepTheRest() {
        val verdicts =
            listOf(
                modelVerdict(at(0), fired = true),
                modelVerdict(at(30), fired = true, onWrist = false),
                modelVerdict(at(60), worn = false),
            )

        assertEquals(
            listOf(
                FilterStep(tMs = at(0).toEpochMilli(), fired = true, worn = true, probability = 0.5, motion = null),
                FilterStep(tMs = at(60).toEpochMilli(), fired = false, worn = false, probability = null, motion = null),
            ),
            verdicts.onWristSteps(),
        )
    }

    @Test
    fun anOffWristStepBreaksARunOfFiredSteps() {
        val verdicts =
            listOf(
                modelVerdict(at(0), fired = true),
                modelVerdict(at(30), fired = true, onWrist = false),
                modelVerdict(at(60), fired = true),
            )

        val stages = ModelFilters.stages(verdicts.onWristSteps())

        assertEquals(2, stages.fired)
        assertEquals(listOf(at(0).toEpochMilli(), at(60).toEpochMilli()), stages.raw)
    }

    @Test
    fun anOffWristHighMotionDoesNotMuteAnAlert() {
        val mute = FilterSwitches(mute = true, persistence = false, cooldown = false)
        val offWristMotion =
            listOf(modelVerdict(at(0), motion = 11.0, onWrist = false), modelVerdict(at(30), fired = true))
        val onWristMotion = listOf(modelVerdict(at(0), motion = 11.0), modelVerdict(at(30), fired = true))

        assertEquals(listOf(at(30).toEpochMilli()), ModelFilters.alerts(offWristMotion.onWristSteps(), mute))
        // Positive control: the same motion on the wrist does mute the alert.
        assertEquals(emptyList<Long>(), ModelFilters.alerts(onWristMotion.onWristSteps(), mute))
    }

    @Test
    fun scoredCountExcludesOffWristSteps() {
        val verdicts =
            listOf(
                modelVerdict(at(0)),
                modelVerdict(at(30), onWrist = false),
                modelVerdict(at(60), worn = false),
                modelVerdict(at(90), worn = false, onWrist = false),
            )

        assertEquals(1, ModelFilters.stages(verdicts.onWristSteps()).scored)
    }
}
