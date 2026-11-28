package pl.thelpy.wear.arousal.engine

/*
 * Arousal field test (debug builds only): the person baseline of `uni-ml-project/replay/pdev.py` (`_step_baseline`,
 * steps mode). Each value minus the median of the same person's earlier steps, with the medians refreshed at fixed
 * instants. The rows and the medians sit in a [PdevStore], so a restart carries on where it stopped.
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

/** Storage of the person baseline: anchor, every recorded step's values, and the medians of the current slot. */
internal interface PdevStore {
    fun anchorMs(): Long?

    fun setAnchorMs(anchorMs: Long)

    fun append(row: PdevRow)

    fun readAll(): List<PdevRow> // in append order

    fun cachedMedians(): CachedMedians?

    fun saveMedians(medians: CachedMedians)

    fun clear() // forget everything (anchor too)
}

/** Keeps everything in memory: the reference the file store is checked against. */
internal class InMemoryPdevStore : PdevStore {
    private var anchor: Long? = null
    private val rows = mutableListOf<PdevRow>()
    private var medians: CachedMedians? = null

    override fun anchorMs(): Long? = anchor

    override fun setAnchorMs(anchorMs: Long) {
        anchor = anchorMs
    }

    override fun append(row: PdevRow) {
        rows.add(row)
    }

    override fun readAll(): List<PdevRow> = rows.toList()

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
        private const val TWO: Double = 2.0
    }

    /** The last recorded time: a step at or before it is not recorded again. */
    private var lastRecordedMs: Long? = store.readAll().lastOrNull()?.tMs

    /** c - median(slot of tMs) per column (NaN where c or the median is NaN), then records [values] for tMs. */
    fun deviationsAndRecord(
        tMs: Long,
        values: DoubleArray,
    ): DoubleArray {
        require(values.size == columns.size) { "expected ${columns.size} values, got ${values.size}" }
        val medians = mediansFor(tMs)
        val deviations = DoubleArray(columns.size) { values[it] - medians[it] }
        record(tMs, values)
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
        val prior = store.readAll().filter { it.tMs < boundary }
        return DoubleArray(columns.size) { medianOf(prior, it) }
    }

    /** The median of the finite values of [column] in [prior], NaN when there are fewer than [minPrior] of them. */
    private fun medianOf(
        prior: List<PdevRow>,
        column: Int,
    ): Double {
        // Primitive arrays: the history grows by 2 880 steps a day and is re-read once per slot.
        val all = DoubleArray(prior.size)
        var count = 0
        for (row in prior) {
            val value = row.values[column]
            if (value.isFinite()) all[count++] = value
        }
        val finite = all.copyOf(count).also { it.sort() }
        if (finite.isEmpty() || finite.size < minPrior) return Double.NaN
        val middle = finite.size / 2
        return if (finite.size % 2 == 1) finite[middle] else (0.0 + finite[middle - 1] + finite[middle]) / TWO
    }

    private fun record(
        tMs: Long,
        values: DoubleArray,
    ) {
        val last = lastRecordedMs
        if (last != null && tMs <= last) return
        store.append(PdevRow(tMs, values.copyOf()))
        lastRecordedMs = tMs
    }
}
