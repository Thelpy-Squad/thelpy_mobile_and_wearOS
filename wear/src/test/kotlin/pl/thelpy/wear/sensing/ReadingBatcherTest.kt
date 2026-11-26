package pl.thelpy.wear.sensing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Arousal test: the batching of one kind's readings ([ReadingBatcher]): 64 readings or 1 s, whichever comes first. */
internal class ReadingBatcherTest {
    private val batches = mutableListOf<List<SensorReading>>()
    private val batcher =
        ReadingBatcher(
            object : TrackerEvents {
                override fun onReadings(readings: List<SensorReading>) {
                    batches.add(readings)
                }

                override fun onError(problem: TrackerProblem) = Unit
            },
        )

    @Test
    fun aSingleReadingWaitsUntilItIsFlushed() {
        val first = reading(0)

        assertTrue(batcher.add(first, nowMs = 0))
        assertTrue(batches.isEmpty())

        batcher.flush()
        assertEquals(listOf(listOf(first)), batches)

        batcher.flush()
        assertEquals(1, batches.size)
    }

    @Test
    fun aReadingOneSecondAfterTheFirstDeliversTheWholeBatch() {
        val first = reading(0)
        val second = reading(999)
        val third = reading(1_000)

        assertTrue(batcher.add(first, nowMs = 0))
        assertFalse(batcher.add(second, nowMs = 999))
        assertTrue(batches.isEmpty())

        assertFalse(batcher.add(third, nowMs = 1_000))
        assertEquals(listOf(listOf(first, second, third)), batches)
    }

    @Test
    fun sixtyFourReadingsGoOutAsOneBatchInArrivalOrder() {
        val readings = (0 until 64).map { reading(it) }

        readings.forEachIndexed { i, reading ->
            assertEquals(i == 0, batcher.add(reading, nowMs = 0))
        }

        assertEquals(listOf(readings), batches)
    }

    @Test
    fun aReadingAfterAFullBatchOpensANewOne() {
        repeat(64) { batcher.add(reading(it), nowMs = 0) }
        assertEquals(1, batches.size)

        assertTrue(batcher.add(reading(64), nowMs = 0))
        assertEquals(1, batches.size)

        batcher.flush()
        assertEquals(listOf(reading(64)), batches.last())
    }

    @Test
    fun flushingAnEmptyBatchDeliversNothing() {
        batcher.flush()

        assertTrue(batches.isEmpty())
    }

    private fun reading(i: Int): SensorReading =
        ScalarReading(Instant.ofEpochMilli(i.toLong()), TrackerKind.PRESSURE, i.toFloat())
}
