package pl.thelpy.wear.arousal.engine

/*
 * The raw watch streams the arousal engine reads, kept for the minutes a step can use. Pure: no Android types, no I/O.
 * Rows follow the reference's rawstore: stable-sorted by ts, exact duplicates dropped (keep first), and pruned as
 * replay/stream does, so a step sees the rows its Python twin sees.
 */

internal const val NS_PER_MS: Long = 1_000_000L

internal const val NS_PER_SECOND: Long = 1_000_000_000L

/** Values of a three-axis stream row. */
private const val AXES = 3

/** Values of a one-value stream row. */
private const val SCALAR = 1

/** Raw stream names as in the raw files (acc, acc_s, gyr, grav, ppg green, prs hPa, lux, stp steps). */
internal enum class RawStream(
    val fileName: String,
    val width: Int,
) {
    ACC("acc", AXES),
    ACC_S("acc_s", AXES),
    GYR("gyr", AXES),
    GRAV("grav", AXES),
    PPG("ppg", SCALAR),
    PRS("prs", SCALAR),
    LUX("lux", SCALAR),
    STP("stp", SCALAR),
}

/** One stream's rows in a time range: ts ascending (stable: arrival order for equal ts), exact duplicates dropped. */
internal class SampleTable(
    val tsMs: LongArray,
    val columns: Array<DoubleArray>,
) {
    val size: Int get() = tsMs.size
}

/**
 * The rows of every raw stream, in arrival order, for the steps still to come. Thread-confined: the caller serialises
 * the calls. Out-of-order adds are allowed; rows() sorts them back.
 */
internal class RawBuffer {
    private val series: Map<RawStream, RawSeries> = RawStream.entries.associateWith { RawSeries(it.width) }

    /** Rows held across all streams. */
    val sampleCount: Int get() = series.values.sumOf { it.size }

    /** Adds a three-axis sample; only for the width-3 streams. */
    fun add3(
        stream: RawStream,
        tsMs: Long,
        x: Double,
        y: Double,
        z: Double,
    ) {
        require(stream.width == AXES) { "${stream.fileName} has ${stream.width} values, not three" }
        series.getValue(stream).add(tsMs, doubleArrayOf(x, y, z))
    }

    /** Adds a one-value sample; only for the width-1 streams. */
    fun add1(
        stream: RawStream,
        tsMs: Long,
        value: Double,
    ) {
        require(stream.width == SCALAR) { "${stream.fileName} has ${stream.width} values, not one" }
        series.getValue(stream).add(tsMs, doubleArrayOf(value))
    }

    /** Whether any stream holds a row with fromMs <= ts < untilMs. */
    fun hasSamplesIn(
        fromMs: Long,
        untilMs: Long,
    ): Boolean = series.values.any { it.countIn(fromMs, untilMs) > 0 }

    /** Drops rows no step at or after [oldestStepMs] can use: lux keeps its light history, the rest the window. */
    fun prune(oldestStepMs: Long) {
        for ((stream, rows) in series) {
            val history = if (stream == RawStream.LUX) LIGHT_HISTORY_MS else WINDOW_MS
            rows.keepFrom(oldestStepMs - history)
        }
    }

    /** Empties every stream. */
    fun clear() {
        series.values.forEach { it.clear() }
    }

    /** The rows of [stream] with fromMs <= ts < untilMs, sorted by ts, exact duplicates dropped. */
    fun rows(
        stream: RawStream,
        fromMs: Long,
        untilMs: Long,
    ): SampleTable = series.getValue(stream).rows(fromMs, untilMs)

    companion object {
        /** The feature window of a step: [t - 150 s, t). */
        const val WINDOW_MS: Long = 150_000L

        /** Lux rows a step needs: ts >= t - 451 s (its labels start at t - 450 s). */
        const val LIGHT_HISTORY_MS: Long = 451_000L

        /** Most rows one stream keeps (about 10 minutes at 50 Hz). Past it the oldest rows by ts are dropped. */
        const val MAX_ROWS_PER_STREAM: Int = 30_000
    }
}

/** One stream's rows in arrival order: a timestamp and [width] values per row, in growable arrays. */
private class RawSeries(
    private val width: Int,
) {
    var size: Int = 0
        private set

    private var tsMs = LongArray(INITIAL_CAPACITY)
    private var columns = Array(width) { DoubleArray(INITIAL_CAPACITY) }

    /** Appends a row; at the cap the oldest row by ts goes, and a row older than all of them is the one not kept. */
    fun add(
        ts: Long,
        values: DoubleArray,
    ) {
        if (size == RawBuffer.MAX_ROWS_PER_STREAM) {
            val oldest = oldestIndex()
            if (ts < tsMs[oldest]) return
            removeAt(oldest)
        }
        if (size == tsMs.size) grow()
        tsMs[size] = ts
        for (c in 0 until width) columns[c][size] = values[c]
        size++
    }

    fun countIn(
        fromMs: Long,
        untilMs: Long,
    ): Int {
        var count = 0
        for (i in 0 until size) if (inRange(i, fromMs, untilMs)) count++
        return count
    }

    /** Compacts in place: keeps the rows with ts >= minMs, in arrival order (out-of-order rows included). */
    fun keepFrom(minMs: Long) {
        var kept = 0
        for (i in 0 until size) {
            if (tsMs[i] < minMs) continue
            tsMs[kept] = tsMs[i]
            for (c in 0 until width) columns[c][kept] = columns[c][i]
            kept++
        }
        size = kept
    }

    fun clear() {
        size = 0
    }

    fun rows(
        fromMs: Long,
        untilMs: Long,
    ): SampleTable {
        val order = indicesIn(fromMs, untilMs)
        val sort = RowSort(tsMs, columns)
        sort.sortByTs(order)
        val kept = sort.dropRepeats(order)
        return SampleTable(
            tsMs = LongArray(kept) { tsMs[order[it]] },
            columns = Array(width) { c -> DoubleArray(kept) { columns[c][order[it]] } },
        )
    }

    private fun inRange(
        index: Int,
        fromMs: Long,
        untilMs: Long,
    ): Boolean = tsMs[index] >= fromMs && tsMs[index] < untilMs

    /** The arrival-order indices of the rows with fromMs <= ts < untilMs. */
    private fun indicesIn(
        fromMs: Long,
        untilMs: Long,
    ): IntArray {
        val indices = IntArray(countIn(fromMs, untilMs))
        var n = 0
        for (i in 0 until size) if (inRange(i, fromMs, untilMs)) indices[n++] = i
        return indices
    }

    private fun oldestIndex(): Int {
        var oldest = 0
        for (i in 1 until size) if (tsMs[i] < tsMs[oldest]) oldest = i
        return oldest
    }

    /** Removes row [index] and keeps the arrival order of the others. */
    private fun removeAt(index: Int) {
        val moved = size - index - 1
        System.arraycopy(tsMs, index + 1, tsMs, index, moved)
        for (c in 0 until width) System.arraycopy(columns[c], index + 1, columns[c], index, moved)
        size--
    }

    private fun grow() {
        val capacity = tsMs.size * 2
        tsMs = tsMs.copyOf(capacity)
        columns = Array(width) { columns[it].copyOf(capacity) }
    }

    private companion object {
        const val INITIAL_CAPACITY = 256
    }
}

/**
 * Orders and de-duplicates the rows of one stream, given by their indices into [tsMs] and [columns], without boxing.
 */
private class RowSort(
    private val tsMs: LongArray,
    private val columns: Array<DoubleArray>,
) {
    /** Stable sort of [indices] by ts: equal ts keep their order in [indices] (arrival order). Bottom-up merge sort. */
    fun sortByTs(indices: IntArray) {
        if (isSortedByTs(indices)) return
        var src = indices
        var dst = IntArray(indices.size)
        var run = 1
        while (run < indices.size) {
            var lo = 0
            while (lo < indices.size) {
                val mid = minOf(lo + run, indices.size)
                val hi = minOf(lo + 2 * run, indices.size)
                mergeRuns(src, dst, lo, mid, hi)
                lo = hi
            }
            val swap = src
            src = dst
            dst = swap
            run *= 2
        }
        if (src !== indices) src.copyInto(indices)
    }

    /**
     * Compacts the ts-sorted [indices] in place: a row equal in every value to an earlier kept row of its ts is
     * dropped. Returns how many rows are kept (the first ones of [indices]).
     */
    fun dropRepeats(indices: IntArray): Int {
        var kept = 0
        var groupStart = 0
        for (k in indices.indices) {
            val row = indices[k]
            if (kept == 0 || tsMs[indices[kept - 1]] != tsMs[row]) groupStart = kept
            val repeat = (groupStart until kept).any { sameValues(indices[it], row) }
            if (!repeat) indices[kept++] = row
        }
        return kept
    }

    private fun isSortedByTs(indices: IntArray): Boolean {
        for (k in 1 until indices.size) if (tsMs[indices[k - 1]] > tsMs[indices[k]]) return false
        return true
    }

    /** Merges the sorted runs src[lo, mid) and src[mid, hi) into dst[lo, hi); on equal ts the left run goes first. */
    private fun mergeRuns(
        src: IntArray,
        dst: IntArray,
        lo: Int,
        mid: Int,
        hi: Int,
    ) {
        var i = lo
        var j = mid
        var k = lo
        while (i < mid && j < hi) {
            if (tsMs[src[j]] < tsMs[src[i]]) {
                dst[k++] = src[j++]
            } else {
                dst[k++] = src[i++]
            }
        }
        while (i < mid) dst[k++] = src[i++]
        while (j < hi) dst[k++] = src[j++]
    }

    /** Equal in every column; NaN equals NaN, as in pandas' duplicate check. */
    private fun sameValues(
        a: Int,
        b: Int,
    ): Boolean =
        columns.all { column ->
            val x = column[a]
            val y = column[b]
            x == y || (x.isNaN() && y.isNaN())
        }
}
