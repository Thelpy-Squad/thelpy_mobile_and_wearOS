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

    fun add(
        ts: Long,
        values: DoubleArray,
    ) {
        if (size == tsMs.size) grow()
        tsMs[size] = ts
        for (c in 0 until width) columns[c][size] = values[c]
        size++
    }

    fun countIn(
        fromMs: Long,
        untilMs: Long,
    ): Int = (0 until size).count { tsMs[it] >= fromMs && tsMs[it] < untilMs }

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
        val inRange = (0 until size).filter { tsMs[it] >= fromMs && tsMs[it] < untilMs }
        val ordered = inRange.sortedBy { tsMs[it] }
        val kept = ArrayList<Int>(ordered.size)
        for (row in ordered) {
            if (!isRepeatOfKept(row, kept)) kept.add(row)
        }
        return SampleTable(
            tsMs = LongArray(kept.size) { tsMs[kept[it]] },
            columns = Array(width) { c -> DoubleArray(kept.size) { columns[c][kept[it]] } },
        )
    }

    /** Whether an earlier kept row has the same ts and the same values (kept rows are in ts order). */
    private fun isRepeatOfKept(
        row: Int,
        kept: List<Int>,
    ): Boolean {
        var j = kept.size - 1
        while (j >= 0 && tsMs[kept[j]] == tsMs[row]) {
            if ((0 until width).all { columns[it][kept[j]] == columns[it][row] }) return true
            j--
        }
        return false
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
