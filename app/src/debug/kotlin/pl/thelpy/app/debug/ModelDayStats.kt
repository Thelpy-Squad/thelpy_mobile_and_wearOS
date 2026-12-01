package pl.thelpy.app.debug

import pl.thelpy.app.debug.model.ModelFilters
import pl.thelpy.app.debug.model.onWristSteps
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.ModelVerdict
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// "Model" section of the debug menu (arousal field test): today's counts of the watch model's verdicts at every
// filter stage, and the latest raw signals with the stages that kept them. Pure functions over the verdicts: nothing
// here reads a sensor value or a file. The filters are in model/ModelFilters.kt; this file only counts what they
// return.

/** How many raw signals the debug menu lists, newest first. */
internal const val MAX_RECENT_SIGNALS = 20

private const val MS_PER_HOUR = 3_600_000.0

/** One raw signal of today: its time, the probability of its own verdict and which later stages kept it. */
internal data class ModelSignal(
    val t: Instant,
    val probability: Double?,
    val persistence: Boolean,
    val mutePersistence: Boolean,
    val mutePersistenceCooldown: Boolean,
)

/** Steps or alerts of one stage today; [perHour] is `null` without scored steps. */
internal data class ModelStageCount(
    val count: Int,
    val perHour: Double?,
)

/**
 * The numbers of the "Model" section for one Warsaw day. [scoredSteps] are today's steps worn on the wrist, the only
 * ones the rates count. [offWristSteps] are worn steps off the wrist: counted, never scored (spec §2.7).
 * [recentSignals] holds at most [MAX_RECENT_SIGNALS] of today's raw signals, newest first.
 */
internal data class ModelDayStats(
    val verdictsToday: Int,
    val scoredSteps: Int,
    val scoredHours: Double,
    val offWristSteps: Int,
    val offWristHours: Double,
    val firedSteps: ModelStageCount,
    val raw: ModelStageCount,
    val persistence: ModelStageCount,
    val mutePersistence: ModelStageCount,
    val mutePersistenceCooldown: ModelStageCount,
    val recentSignals: List<ModelSignal>,
)

/**
 * The day's numbers over [verdicts]. The caller loads them from the start of [today] minus 24 hours (the MODEL
 * decision's lookback), so persistence, mute and cooldown see the same history as the decision. A verdict is on
 * [today] when its time falls on that date in [zone]. The filters get the on-wrist verdicts only ([onWristSteps]): an
 * off-wrist verdict is a gap for every stage.
 *
 * Kept-by rule: a later-stage alert at time `a` belongs to the latest raw signal `r <= a`, because persistence moves a
 * signal later within its run and mute moves it to the end of the muted stretch. A raw signal is kept by a stage when
 * at least one alert of that stage belongs to it. Its probability is the one of its own verdict. The stage counts are
 * by the alert's own time, so a persistence alert at 00:00:30 counts today even if it belongs to yesterday's signal.
 */
internal fun modelDayStats(
    verdicts: List<ModelVerdict>,
    today: LocalDate,
    zone: ZoneId = WARSAW_ZONE,
): ModelDayStats {
    val onDay: (Long) -> Boolean = { isOn(it, today, zone) }
    val steps = verdicts.onWristSteps()
    val stages = ModelFilters.stages(steps)
    val stepsToday = steps.filter { onDay(it.tMs) }
    val scoredSteps = stepsToday.count { it.worn }
    val scoredHours = scoredSteps * ModelFilters.STEP_MS / MS_PER_HOUR
    val offWristSteps = verdicts.count { it.worn && !it.onWrist && onDay(it.t.toEpochMilli()) }
    val raw = stages.raw
    val persistence = keptSignals(raw, stages.persistence)
    val mutePersistence = keptSignals(raw, stages.mutePersistence)
    val cooldown = keptSignals(raw, stages.mutePersistenceCooldown)
    return ModelDayStats(
        verdictsToday = verdicts.count { onDay(it.t.toEpochMilli()) },
        scoredSteps = scoredSteps,
        scoredHours = scoredHours,
        offWristSteps = offWristSteps,
        offWristHours = offWristSteps * ModelFilters.STEP_MS / MS_PER_HOUR,
        firedSteps = stageCount(stepsToday.count { it.fired }, scoredSteps, scoredHours),
        raw = stageCount(raw.count(onDay), scoredSteps, scoredHours),
        persistence = stageCount(stages.persistence.count(onDay), scoredSteps, scoredHours),
        mutePersistence = stageCount(stages.mutePersistence.count(onDay), scoredSteps, scoredHours),
        mutePersistenceCooldown = stageCount(stages.mutePersistenceCooldown.count(onDay), scoredSteps, scoredHours),
        recentSignals = modelSignals(verdicts, today, zone).takeLast(MAX_RECENT_SIGNALS).reversed(),
    )
}

/**
 * Every raw signal of [day] (oldest first) with its probability and the later stages that kept it: the rows of the
 * "Model" section's signal list, and the markers of the day chart. Same filters and kept-by rule as [modelDayStats];
 * [verdicts] may cover more than the day, so the history of the filters is in them.
 */
internal fun modelSignals(
    verdicts: List<ModelVerdict>,
    day: LocalDate,
    zone: ZoneId = WARSAW_ZONE,
): List<ModelSignal> {
    val onDay: (Long) -> Boolean = { isOn(it, day, zone) }
    val steps = verdicts.onWristSteps()
    val stages = ModelFilters.stages(steps)
    val raw = stages.raw
    val persistence = keptSignals(raw, stages.persistence)
    val mutePersistence = keptSignals(raw, stages.mutePersistence)
    val cooldown = keptSignals(raw, stages.mutePersistenceCooldown)
    val probabilityAt = steps.associate { it.tMs to it.probability }
    return raw
        .filter(onDay)
        .map { t ->
            ModelSignal(
                t = Instant.ofEpochMilli(t),
                probability = probabilityAt[t],
                persistence = t in persistence,
                mutePersistence = t in mutePersistence,
                mutePersistenceCooldown = t in cooldown,
            )
        }
}

/** A count with its rate per scored hour: no rate without scored steps. */
private fun stageCount(
    count: Int,
    scoredSteps: Int,
    scoredHours: Double,
): ModelStageCount = ModelStageCount(count, if (scoredSteps == 0) null else count / scoredHours)

/** The raw signals (sorted epoch ms) that the alerts of a later stage belong to: see [modelDayStats]. */
private fun keptSignals(
    raw: List<Long>,
    later: List<Long>,
): Set<Long> = later.mapNotNullTo(mutableSetOf()) { latestAtOrBefore(raw, it) }

/** The last element of the sorted [raw] that is at most [t], or `null` when every element is later. */
private fun latestAtOrBefore(
    raw: List<Long>,
    t: Long,
): Long? {
    val index = raw.binarySearch(t)
    // A missing [t] gives -(insertion point) - 1, so the element before the insertion point is at -index - 2.
    val position = if (index >= 0) index else -index - 2
    return raw.getOrNull(position)
}

private fun isOn(
    epochMs: Long,
    today: LocalDate,
    zone: ZoneId,
): Boolean = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate() == today
