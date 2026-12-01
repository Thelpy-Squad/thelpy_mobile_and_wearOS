package pl.thelpy.app.arousal

import pl.thelpy.core.model.ModelVerdict

/**
 * The filter input of a list of verdicts: only the on-wrist ones (spec §2.7), so an off-wrist verdict is a gap — it
 * never fires, never mutes and breaks a run. Used by the moment decision, the debug MODEL survey and the debug menu
 * counts.
 */
internal fun List<ModelVerdict>.onWristSteps(): List<FilterStep> =
    filter { it.onWrist }.map { FilterStep(it.t.toEpochMilli(), it.fired, it.worn, it.probability, it.motion) }
