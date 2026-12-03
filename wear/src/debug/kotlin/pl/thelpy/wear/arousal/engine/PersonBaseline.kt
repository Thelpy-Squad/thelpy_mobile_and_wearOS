package pl.thelpy.wear.arousal.engine

/*
 * Arousal field test (debug builds only): the person baseline of `uni-ml-project/replay/pdev.py` (`_step_baseline`,
 * steps mode). Each value minus the median of the same person's earlier steps, with the medians refreshed at fixed
 * instants. Only the on-wrist steps feed the medians (the replay's `record` mask, `model.pdev_record = "on_wrist"`): an
 * off-wrist step gets its deviation, but its values are never stored. The rows and the medians sit in a [PdevStore],
 * so a restart carries on where it stopped.
 */

/** One recorded step: its time (epoch ms) and its base values, in the column order of the baseline. */
internal class PdevRow(
    val tMs: Long,
    val values: DoubleArray,
)

/** The medians of one refresh slot, taken over the steps recorded before the slot started. */
internal class CachedMedians(
    val slot: Long,
    val medians: DoubleArray,
)

/**
 * The recorded steps in primitive arrays: the times, then one growable array per column (no object per step). The
 * times strictly increase: [add] refuses a row that does not come after the last one.
 */
internal class PdevRows {
    var size: Int = 0
        private set

    private var times = LongArray(INITIAL_CAPACITY)

    /** One array per column; sized by the first row. */
    private var columns: Array<DoubleArray> = emptyArray()

    /** Whether a row at [tMs] may be added: it must come after the last one. */
    fun accepts(tMs: Long): Boolean = size == 0 || tMs > times[size - 1]

    fun timeAt(index: Int): Long {
        require(index in 0 until size) { "row $index of $size" }
        return times[index]
    }

    fun valueAt(
        column: Int,
        index: Int,
    ): Double {
        require(index in 0 until size) { "row $index of $size" }
        return columns[column][index]
    }

    fun add(
        tMs: Long,
        values: DoubleArray,
    ) {
        require(accepts(tMs)) { "row at $tMs does not come after the last row" }
        if (size == 0 && columns.size != values.size) columns = Array(values.size) { DoubleArray(times.size) }
        require(values.size == columns.size) { "expected ${columns.size} values, got ${values.size}" }
        if (size == times.size) grow()
        times[size] = tMs
        for (c in columns.indices) columns[c][size] = values[c]
        size++
    }

    /** The finite values of [column] over the rows with tMs < [untilMs], in row order, in an array of their own. */
    fun finiteValuesBefore(
        column: Int,
        untilMs: Long,
    ): DoubleArray {
        if (size == 0) return DoubleArray(0)
        val values = columns[column]
        var count = 0
        for (i in 0 until size) if (times[i] < untilMs && values[i].isFinite()) count++
        val finite = DoubleArray(count)
        var n = 0
        for (i in 0 until size) if (times[i] < untilMs && values[i].isFinite()) finite[n++] = values[i]
        return finite
    }

    /** Drops the rows with tMs >= [tMs]; returns how many rows are left. */
    fun truncateFrom(tMs: Long): Int {
        var kept = 0
        while (kept < size && times[kept] < tMs) kept++
        size = kept
        return kept
    }

    fun clear() {
        size = 0
    }

    private fun grow() {
        val capacity = times.size * 2
        times = times.copyOf(capacity)
        columns = Array(columns.size) { columns[it].copyOf(capacity) }
    }

    private companion object {
        const val INITIAL_CAPACITY = 256
    }
}

/** Storage of the person baseline: anchor, every recorded step's values, and the medians of the current slot. */
internal interface PdevStore {
    fun anchorMs(): Long?

    fun setAnchorMs(anchorMs: Long)

    /** Rows held, in time order (their times strictly increase). */
    val rowCount: Int

    fun timeAt(index: Int): Long

    fun valueAt(
        column: Int,
        index: Int,
    ): Double

    /** Adds a row after the last one: its time must be later than every stored time. */
    fun append(row: PdevRow)

    /** The finite values of [column] over the rows before [untilMs], in a new array the caller may sort. */
    fun finiteValuesBefore(
        column: Int,
        untilMs: Long,
    ): DoubleArray

    /** Drops the rows at or after [tMs] (the clock moved back) and the cached medians, which may have used them. */
    fun truncateFrom(tMs: Long)

    fun cachedMedians(): CachedMedians?

    fun saveMedians(medians: CachedMedians)

    fun clear() // forget everything (anchor too)
}

/** Keeps everything in memory: the reference the file store is checked against. */
internal class InMemoryPdevStore : PdevStore {
    private var anchor: Long? = null
    private val rows = PdevRows()
    private var medians: CachedMedians? = null

    override fun anchorMs(): Long? = anchor

    override fun setAnchorMs(anchorMs: Long) {
        anchor = anchorMs
    }

    override val rowCount: Int get() = rows.size

    override fun timeAt(index: Int): Long = rows.timeAt(index)

    override fun valueAt(
        column: Int,
        index: Int,
    ): Double = rows.valueAt(column, index)

    override fun append(row: PdevRow) {
        rows.add(row.tMs, row.values)
    }

    override fun finiteValuesBefore(
        column: Int,
        untilMs: Long,
    ): DoubleArray = rows.finiteValuesBefore(column, untilMs)

    override fun truncateFrom(tMs: Long) {
        rows.truncateFrom(tMs)
        medians = null
    }

    override fun cachedMedians(): CachedMedians? = medians

    override fun saveMedians(medians: CachedMedians) {
        this.medians = medians
    }

    override fun clear() {
        anchor = null
        rows.clear()
        medians = null
    }
}

/**
 * The person baseline: each column minus the median of the earlier steps. The slots of [refreshMs] share one median
 * set, computed over the steps recorded before the slot started and reused until the next slot.
 *
 * A step that is not after the last recorded one is skipped when it is within [CLOCK_TOLERANCE_MS] of it (a repeat or
 * jitter). When the clock has moved back further than that, the rows from the new time on are dropped and the step is
 * recorded as the new present ([clockResets] counts these). [minPrior] counts the recorded (on-wrist) values only, and
 * the refresh instants do not depend on which steps were recorded.
 */
internal class PersonBaseline(
    val columns: List<String>,
    val minPrior: Int,
    val refreshMs: Long,
    private val store: PdevStore,
) {
    companion object {
        const val DEFAULT_REFRESH_MS: Long = 3_600_000L
        const val ANCHOR_UNIT_MS: Long = 60_000L

        /** How far back a step may be, against the last recorded one, and still count as jitter (10 min). */
        const val CLOCK_TOLERANCE_MS: Long = 600_000L
        private const val TWO: Double = 2.0
    }

    /** How many times the clock moved back by more than [CLOCK_TOLERANCE_MS]; for the caller's debug log. */
    var clockResets: Int = 0
        private set

    /** The last recorded time: a step at or before it is not recorded again. */
    private var lastRecordedMs: Long? = lastStoredMs()

    /**
     * c - median(slot of tMs) per column (NaN where c or the median is NaN). When [record] is true (an on-wrist step),
     * [values] are then stored for tMs; when false (off the wrist) the store is left as it is, so the step does not
     * enter any later median. The clock check and the slot's medians run either way, so the anchor and the refreshes
     * do not depend on the wrist.
     */
    fun deviationsAndRecord(
        tMs: Long,
        values: DoubleArray,
        record: Boolean,
    ): DoubleArray {
        require(values.size == columns.size) { "expected ${columns.size} values, got ${values.size}" }
        if (movedBack(tMs)) resetClock(tMs)
        val medians = mediansFor(tMs)
        val deviations = DoubleArray(columns.size) { values[it] - medians[it] }
        if (record) recordStep(tMs, values)
        return deviations
    }

    /** The medians that apply at tMs: the cached set while its slot lasts, recomputed when the slot changes. */
    fun mediansFor(tMs: Long): DoubleArray {
        val anchor = store.anchorMs() ?: startAnchor(tMs)
        val slot = (tMs - anchor).floorDiv(refreshMs)
        val cached = store.cachedMedians()
        if (cached != null && cached.slot == slot) return cached.medians
        val medians = computeMedians(slot, anchor)
        store.saveMedians(CachedMedians(slot, medians))
        return medians
    }

    fun clear() {
        store.clear()
        lastRecordedMs = null
    }

    private fun startAnchor(tMs: Long): Long {
        val anchor = tMs.floorDiv(ANCHOR_UNIT_MS) * ANCHOR_UNIT_MS
        store.setAnchorMs(anchor)
        return anchor
    }

    private fun computeMedians(
        slot: Long,
        anchor: Long,
    ): DoubleArray {
        val boundary = anchor + slot * refreshMs
        return DoubleArray(columns.size) { medianOf(it, boundary) }
    }

    /** The median of the finite values of [column] before [boundary], NaN when there are fewer than [minPrior]. */
    private fun medianOf(
        column: Int,
        boundary: Long,
    ): Double {
        // The store returns a fresh array of the finite values: sorting it here needs no further copy.
        val finite = store.finiteValuesBefore(column, boundary)
        if (finite.isEmpty() || finite.size < minPrior) return Double.NaN
        finite.sort()
        val middle = finite.size / 2
        return if (finite.size % 2 == 1) finite[middle] else (0.0 + finite[middle - 1] + finite[middle]) / TWO
    }

    /** Whether tMs is more than [CLOCK_TOLERANCE_MS] before the last recorded step. */
    private fun movedBack(tMs: Long): Boolean {
        val last = lastRecordedMs ?: return false
        return last - tMs > CLOCK_TOLERANCE_MS
    }

    /**
     * Drops the rows from tMs on, since the clock went back. The anchor stays while rows remain; with none left it is
     * set anew from tMs (floored to the minute).
     */
    private fun resetClock(tMs: Long) {
        clockResets++
        store.truncateFrom(tMs)
        if (store.rowCount == 0) store.setAnchorMs(tMs.floorDiv(ANCHOR_UNIT_MS) * ANCHOR_UNIT_MS)
        lastRecordedMs = lastStoredMs()
    }

    private fun recordStep(
        tMs: Long,
        values: DoubleArray,
    ) {
        val last = lastRecordedMs
        if (last != null && tMs <= last) return
        store.append(PdevRow(tMs, values))
        lastRecordedMs = tMs
    }

    private fun lastStoredMs(): Long? {
        val count = store.rowCount
        return if (count == 0) null else store.timeAt(count - 1)
    }
}
