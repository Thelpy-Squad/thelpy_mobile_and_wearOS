package pl.thelpy.app.arousal

// Alert filters of the on-watch model (every build, D-104): a port of replay/filters.py (ActivityMute, Persistence,
// events_from_fire, Cooldown) with the default configs of replay/config.py. Pure functions over the watch's verdicts:
// nothing here reads a sensor value or a file. The Python code is the reference; ModelFiltersGoldenTest keeps the two
// equal, so change them together.

/** One verdict as the filters see it: its time (epoch ms, multiple of 30 s), the watch's fire decision, motion. */
internal data class FilterStep(
    val tMs: Long,
    val fired: Boolean,
    val worn: Boolean,
    val probability: Double?,
    val motion: Double?,
)

/** Which optional filters are on (all for the moments; the debug menu switches for the field test's survey). */
internal data class FilterSwitches(
    val mute: Boolean,
    val persistence: Boolean,
    val cooldown: Boolean,
)

/** Every stage of the replay pipeline over one list of steps (alert times in epoch ms, oldest first). */
internal data class FilterStages(
    val scored: Int,
    val fired: Int,
    val raw: List<Long>,
    val persistence: List<Long>,
    val mutePersistence: List<Long>,
    val mutePersistenceCooldown: List<Long>,
)

// One function per replay filter plus their small helpers; splitting the port would hide its one-to-one mapping.
@Suppress("TooManyFunctions")
internal object ModelFilters {
    const val STEP_MS: Long = 30_000
    const val MUTE_MS: Long = 600_000 // MuteCfg.minutes = 10
    const val MOTION_THRESHOLD: Double = 10.0 // MuteCfg.motion_threshold
    const val PERSISTENCE_K: Int = 3 // PersistenceCfg.k
    const val PERSISTENCE_M: Int = 4 // PersistenceCfg.m
    const val COOLDOWN_MS: Long = 1_800_000 // CooldownCfg.minutes = 30 (no daily limit, no quiet hours)

    /**
     * Sorted by t, with one step per t: the first of equal times is kept. The filters below expect this order, so
     * [alerts] and [stages] call it first.
     */
    fun normalize(steps: List<FilterStep>): List<FilterStep> = steps.sortedBy { it.tMs }.distinctBy { it.tMs }

    /**
     * ActivityMute: a step is muted when a step with motion above [MOTION_THRESHOLD] lies in (t - [MUTE_MS], t], the
     * step itself included. Uses all steps, worn or not. [steps] must be normalized.
     */
    fun mute(
        steps: List<FilterStep>,
        fire: BooleanArray,
    ): BooleanArray {
        requireOneFlagPerStep(steps, fire)
        val high = steps.filter { isHighMotion(it.motion) }.map { it.tMs }
        return BooleanArray(steps.size) { index ->
            val t = steps[index].tMs
            val muted = countAtMost(high, t) > countAtMost(high, t - MUTE_MS)
            fire[index] && !muted
        }
    }

    /**
     * Persistence: a step fires when at least [PERSISTENCE_K] of the last [PERSISTENCE_M] grid steps fired, itself
     * included. The grid runs every 30 s from the first step to the last one and is anchored at the first step; a grid
     * step without a verdict counts as not fired. [steps] must be normalized, and every step must lie on the grid: the
     * ingest only stores 30 s multiples, so a step off it is a bug and is rejected.
     */
    fun persistence(
        steps: List<FilterStep>,
        fire: BooleanArray,
    ): BooleanArray {
        requireOneFlagPerStep(steps, fire)
        if (steps.isEmpty()) return fire.copyOf()
        val first = steps.first().tMs
        val raw = IntArray(gridIndex(steps.last().tMs, first) + 1)
        for (index in steps.indices) {
            if (fire[index]) raw[gridIndex(steps[index].tMs, first)] = 1
        }
        val count = rollingCount(raw)
        return BooleanArray(steps.size) { index -> count[gridIndex(steps[index].tMs, first)] >= PERSISTENCE_K }
    }

    /**
     * events_from_fire: the t of each rising edge, that is the first step of each run of fired steps. A gap of more
     * than [STEP_MS] between two consecutive steps breaks a run. [steps] must be normalized.
     */
    fun risingEdges(
        steps: List<FilterStep>,
        fire: BooleanArray,
    ): List<Long> {
        requireOneFlagPerStep(steps, fire)
        return steps.indices
            .filter { index -> fire[index] && !continuesRun(steps, fire, index) }
            .map { index -> steps[index].tMs }
    }

    /**
     * Cooldown: keeps an alert only when it is at least [COOLDOWN_MS] after the last kept one. [alerts] are in time
     * order, as the rising edges are.
     */
    fun cooldown(alerts: List<Long>): List<Long> {
        val kept = mutableListOf<Long>()
        for (t in alerts) {
            val last = kept.lastOrNull()
            if (last == null || t - last >= COOLDOWN_MS) kept.add(t)
        }
        return kept
    }

    /** The alerts under [switches], in the replay's order: mute, persistence, rising edges, cooldown. */
    fun alerts(
        steps: List<FilterStep>,
        switches: FilterSwitches,
    ): List<Long> {
        val sorted = normalize(steps)
        var fire = firedFlags(sorted)
        if (switches.mute) fire = mute(sorted, fire)
        if (switches.persistence) fire = persistence(sorted, fire)
        val edges = risingEdges(sorted, fire)
        return if (switches.cooldown) cooldown(edges) else edges
    }

    /** Every stage, whatever the switches are. */
    fun stages(steps: List<FilterStep>): FilterStages {
        val sorted = normalize(steps)
        val fired = firedFlags(sorted)
        val mutePersistence = risingEdges(sorted, persistence(sorted, mute(sorted, fired)))
        return FilterStages(
            scored = sorted.count { it.worn },
            fired = sorted.count { it.fired },
            raw = risingEdges(sorted, fired),
            persistence = risingEdges(sorted, persistence(sorted, fired)),
            mutePersistence = mutePersistence,
            mutePersistenceCooldown = cooldown(mutePersistence),
        )
    }

    private fun firedFlags(steps: List<FilterStep>): BooleanArray = BooleanArray(steps.size) { steps[it].fired }

    private fun isHighMotion(motion: Double?): Boolean = motion != null && motion > MOTION_THRESHOLD

    private fun continuesRun(
        steps: List<FilterStep>,
        fire: BooleanArray,
        index: Int,
    ): Boolean = index > 0 && fire[index - 1] && steps[index].tMs - steps[index - 1].tMs <= STEP_MS

    /** Index of [tMs] on the 30 s grid that starts at [first]; a time off the grid is rejected. */
    private fun gridIndex(
        tMs: Long,
        first: Long,
    ): Int {
        val offset = tMs - first
        require(offset % STEP_MS == 0L) { "step at $tMs is off the 30 s grid from $first" }
        return (offset / STEP_MS).toInt()
    }

    /** Sum of the last [PERSISTENCE_M] values at each index, fewer at the start (pandas rolling(m, min_periods=1)). */
    private fun rollingCount(raw: IntArray): IntArray {
        val count = IntArray(raw.size)
        var sum = 0
        for (index in raw.indices) {
            sum += raw[index]
            if (index >= PERSISTENCE_M) sum -= raw[index - PERSISTENCE_M]
            count[index] = sum
        }
        return count
    }

    /** How many of the sorted [values] are <= [value]. */
    private fun countAtMost(
        values: List<Long>,
        value: Long,
    ): Int {
        var low = 0
        var high = values.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (values[middle] <= value) low = middle + 1 else high = middle
        }
        return low
    }

    private fun requireOneFlagPerStep(
        steps: List<FilterStep>,
        fire: BooleanArray,
    ) {
        require(steps.size == fire.size) { "one fire flag per step: ${fire.size} flags for ${steps.size} steps" }
    }
}
