package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class RawBufferTest {
    private val t = 1_000_000L

    @Test
    fun outOfOrderAddsComeBackSortedByTimestamp() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.PRS, 300, 3.0)
        buffer.add1(RawStream.PRS, 100, 1.0)
        buffer.add1(RawStream.PRS, 200, 2.0)

        val rows = buffer.rows(RawStream.PRS, 0, 1_000)
        assertArrayEquals(longArrayOf(100, 200, 300), rows.tsMs)
        assertArrayEquals(doubleArrayOf(1.0, 2.0, 3.0), rows.columns[0], 0.0)
    }

    @Test
    fun equalTimestampsWithDifferentValuesKeepArrivalOrder() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.LUX, 100, 7.0)
        buffer.add1(RawStream.LUX, 100, 8.0)
        buffer.add1(RawStream.LUX, 100, 9.0)

        val rows = buffer.rows(RawStream.LUX, 0, 1_000)
        assertArrayEquals(longArrayOf(100, 100, 100), rows.tsMs)
        assertArrayEquals(doubleArrayOf(7.0, 8.0, 9.0), rows.columns[0], 0.0)
    }

    @Test
    fun exactDuplicatesAreDroppedEvenWhenNotConsecutive() {
        val buffer = RawBuffer()
        buffer.add3(RawStream.ACC, 100, 1.0, 2.0, 3.0)
        buffer.add3(RawStream.ACC, 200, 4.0, 5.0, 6.0)
        buffer.add3(RawStream.ACC, 100, 1.0, 2.0, 3.0)

        val rows = buffer.rows(RawStream.ACC, 0, 1_000)
        assertArrayEquals(longArrayOf(100, 200), rows.tsMs)
        assertArrayEquals(doubleArrayOf(1.0, 4.0), rows.columns[0], 0.0)
        assertArrayEquals(doubleArrayOf(2.0, 5.0), rows.columns[1], 0.0)
        assertArrayEquals(doubleArrayOf(3.0, 6.0), rows.columns[2], 0.0)
    }

    @Test
    fun rangeIsFromInclusiveUntilExclusive() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.STP, 99, 1.0)
        buffer.add1(RawStream.STP, 100, 2.0)
        buffer.add1(RawStream.STP, 199, 3.0)
        buffer.add1(RawStream.STP, 200, 4.0)

        assertArrayEquals(longArrayOf(100, 199), buffer.rows(RawStream.STP, 100, 200).tsMs)
    }

    @Test
    fun pruneKeepsWhatTheNextStepNeeds() {
        val buffer = RawBuffer()
        val next = t
        buffer.add3(RawStream.ACC, next - RawBuffer.WINDOW_MS - 1, 0.0, 0.0, 0.0)
        buffer.add3(RawStream.ACC, next - RawBuffer.WINDOW_MS, 1.0, 0.0, 0.0)
        buffer.add1(RawStream.LUX, next - RawBuffer.WINDOW_MS - 1, 5.0)
        buffer.add1(RawStream.LUX, next - RawBuffer.LIGHT_HISTORY_MS, 6.0)
        buffer.add1(RawStream.LUX, next - RawBuffer.LIGHT_HISTORY_MS - 1, 7.0)

        buffer.prune(next)

        assertArrayEquals(longArrayOf(next - RawBuffer.WINDOW_MS), buffer.rows(RawStream.ACC, 0, Long.MAX_VALUE).tsMs)
        assertArrayEquals(
            longArrayOf(next - RawBuffer.LIGHT_HISTORY_MS, next - RawBuffer.WINDOW_MS - 1),
            buffer.rows(RawStream.LUX, 0, Long.MAX_VALUE).tsMs,
        )
        assertEquals(3, buffer.sampleCount)
    }

    @Test
    fun pruneCompactsOutOfOrderRows() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.PRS, t, 1.0)
        buffer.add1(RawStream.PRS, t - RawBuffer.WINDOW_MS - 10, 2.0)
        buffer.add1(RawStream.PRS, t - 5_000, 3.0)

        buffer.prune(t)

        assertArrayEquals(longArrayOf(t - 5_000, t), buffer.rows(RawStream.PRS, 0, Long.MAX_VALUE).tsMs)
    }

    @Test
    fun hasSamplesInUsesTheSameRange() {
        val buffer = RawBuffer()
        assertFalse(buffer.hasSamplesIn(0, 1_000))
        buffer.add1(RawStream.STP, 500, 1.0)

        assertTrue(buffer.hasSamplesIn(500, 501))
        assertTrue(buffer.hasSamplesIn(0, 501))
        assertFalse(buffer.hasSamplesIn(501, 1_000))
        assertFalse(buffer.hasSamplesIn(0, 500))
    }

    @Test
    fun clearEmptiesEveryStream() {
        val buffer = RawBuffer()
        buffer.add3(RawStream.GYR, 1, 0.0, 0.0, 0.0)
        buffer.add1(RawStream.PPG, 2, 0.0)
        assertEquals(2, buffer.sampleCount)

        buffer.clear()

        assertEquals(0, buffer.sampleCount)
        assertEquals(0, buffer.rows(RawStream.GYR, 0, Long.MAX_VALUE).size)
    }

    @Test
    fun widthIsCheckedPerStream() {
        val buffer = RawBuffer()
        expectRejected { buffer.add1(RawStream.ACC, 1, 0.0) }
        expectRejected { buffer.add3(RawStream.PPG, 1, 0.0, 0.0, 0.0) }
        assertEquals(0, buffer.sampleCount)
    }

    @Test
    fun growsBeyondTheInitialCapacity() {
        val buffer = RawBuffer()
        for (i in 0 until 1_000) buffer.add1(RawStream.PPG, i.toLong(), i.toDouble())

        val rows = buffer.rows(RawStream.PPG, 0, 1_000)
        assertEquals(1_000, rows.size)
        assertEquals(999.0, rows.columns[0][999], 0.0)
    }

    @Test
    fun aStreamKeepsTheNewestRowsUpToTheCap() {
        val buffer = RawBuffer()
        val cap = RawBuffer.MAX_ROWS_PER_STREAM
        for (i in 1..cap + 10) buffer.add1(RawStream.PPG, i.toLong(), i.toDouble())

        assertEquals(cap, buffer.sampleCount)
        val rows = buffer.rows(RawStream.PPG, 0, Long.MAX_VALUE)
        assertEquals(cap, rows.size)
        assertEquals(11L, rows.tsMs.first())
        assertEquals((cap + 10).toLong(), rows.tsMs.last())

        buffer.add1(RawStream.PPG, 0, 0.0) // older than every kept row: it is the one not kept
        assertEquals(cap, buffer.sampleCount)
        assertEquals(11L, buffer.rows(RawStream.PPG, 0, Long.MAX_VALUE).tsMs.first())
    }

    @Test
    fun nanValuesAreDuplicatesOfEachOther() {
        val buffer = RawBuffer()
        buffer.add1(RawStream.PPG, 100, Double.NaN)
        buffer.add1(RawStream.PPG, 100, Double.NaN)
        buffer.add1(RawStream.PPG, 100, 1.0)

        val rows = buffer.rows(RawStream.PPG, 0, 1_000)
        assertArrayEquals(longArrayOf(100, 100), rows.tsMs)
        assertTrue(rows.columns[0][0].isNaN())
        assertEquals(1.0, rows.columns[0][1], 0.0)
    }

    @Test
    fun nanInOneColumnOnlyStillMakesAnExactDuplicate() {
        val buffer = RawBuffer()
        buffer.add3(RawStream.ACC, 100, 1.0, Double.NaN, 3.0)
        buffer.add3(RawStream.ACC, 100, 1.0, Double.NaN, 3.0)
        buffer.add3(RawStream.ACC, 100, 1.0, 2.0, 3.0)

        assertArrayEquals(longArrayOf(100, 100), buffer.rows(RawStream.ACC, 0, 1_000).tsMs)
    }

    @Test
    fun rowsMatchAStableSortWithExactDuplicatesDropped() {
        val random = Random(SORT_SEED)
        val buffer = RawBuffer()
        val added = mutableListOf<Pair<Long, Double>>()
        repeat(SORT_ROWS) {
            val ts = random.nextInt(0, SORT_TIMES).toLong()
            val value = listOf(0.0, 1.0, Double.NaN)[random.nextInt(3)]
            buffer.add1(RawStream.STP, ts, value)
            added.add(ts to value)
        }

        val kept = mutableListOf<Pair<Long, Double>>()
        for (row in added.sortedBy { it.first }) {
            val repeated = kept.any { it.first == row.first && sameValue(it.second, row.second) }
            if (!repeated) kept.add(row)
        }
        val rows = buffer.rows(RawStream.STP, 0, 1_000)
        assertArrayEquals(kept.map { it.first }.toLongArray(), rows.tsMs)
        assertArrayEquals(kept.map { it.second }.toDoubleArray(), rows.columns[0], 0.0)
    }

    private fun sameValue(
        a: Double,
        b: Double,
    ): Boolean = a == b || (a.isNaN() && b.isNaN())

    private fun expectRejected(block: () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        fail("expected an IllegalArgumentException")
    }

    private companion object {
        const val SORT_SEED = 4
        const val SORT_ROWS = 400
        const val SORT_TIMES = 40
    }
}
