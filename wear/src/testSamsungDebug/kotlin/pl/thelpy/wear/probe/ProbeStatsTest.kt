package pl.thelpy.wear.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The probe's statistics (samsungDebug only): rates, intervals, channel summaries, histograms. */
internal class ProbeStatsTest {
    @Test
    fun fiftyOneEventsSpacedTwentyMillisecondsMeasureFiftyHertz() {
        val stats = ProbeStats()
        for (i in 0 until 51) stats.onEvent(i * 20.0)
        assertEquals(50.0, requireNotNull(stats.measuredHz()), 1e-9)
    }

    @Test
    fun fewerThanTwoEventsGiveNoRateOrInterval() {
        val stats = ProbeStats()
        assertNull(stats.measuredHz())
        assertNull(stats.dtMedianMs())
        assertNull(stats.dtP95Ms())
        stats.onEvent(1_000.0)
        assertNull(stats.measuredHz())
        assertNull(stats.dtMedianMs())
        assertNull(stats.dtP95Ms())
    }

    @Test
    fun eventsAtOneInstantGiveNoRate() {
        val stats = ProbeStats()
        repeat(3) { stats.onEvent(5.0) }
        assertNull(stats.measuredHz())
    }

    @Test
    fun outOfOrderBatchesAreSortedBeforeTheRateAndIntervals() {
        val stats = ProbeStats()
        listOf(40.0, 0.0, 20.0, 60.0).forEach(stats::onEvent)
        assertEquals(50.0, requireNotNull(stats.measuredHz()), 1e-9)
        assertEquals(20.0, requireNotNull(stats.dtMedianMs()), 1e-9)
        assertEquals(20.0, requireNotNull(stats.dtP95Ms()), 1e-9)
    }

    @Test
    fun channelGivesMinMaxMeanAndCount() {
        val stats = ProbeStats()
        listOf(1.0, 5.0, 3.0).forEach { stats.value("bpm", it) }
        val bpm = requireNotNull(stats.channels()["bpm"])
        assertEquals(1.0, bpm.min, 0.0)
        assertEquals(5.0, bpm.max, 0.0)
        assertEquals(3.0, bpm.mean, 1e-9)
        assertEquals(3, bpm.count)
        assertNull(bpm.histogram)
    }

    @Test
    fun histogramCountsStatusValuesOnlyWhereAsked() {
        val stats = ProbeStats()
        stats.value("status", 0.0, histogram = true)
        stats.value("status", 0.0, histogram = true)
        stats.value("status", 3.0, histogram = true)
        stats.value("bpm", 60.0)
        val channels = stats.channels()
        assertEquals(mapOf(0L to 2, 3L to 1), channels["status"]?.histogram)
        assertNull(channels["bpm"]?.histogram)
    }

    @Test
    fun nanAndInfinityAreIgnored() {
        val stats = ProbeStats()
        stats.value("x", Double.NaN)
        stats.value("x", Double.POSITIVE_INFINITY)
        stats.value("x", Double.NEGATIVE_INFINITY)
        assertTrue(stats.channels().isEmpty())
        stats.value("x", 2.0)
        val x = requireNotNull(stats.channels()["x"])
        assertEquals(1, x.count)
        assertEquals(2.0, x.min, 0.0)
        assertEquals(2.0, x.max, 0.0)
        assertEquals(2.0, x.mean, 0.0)
    }

    @Test
    fun medianAndP95OfIntervals() {
        val stats = ProbeStats()
        listOf(0.0, 10.0, 20.0, 30.0, 40.0, 1_040.0).forEach(stats::onEvent)
        // Gaps 10, 10, 10, 10, 1000: the median is 10, the nearest-rank 95th percentile is the largest gap.
        assertEquals(10.0, requireNotNull(stats.dtMedianMs()), 1e-9)
        assertEquals(1_000.0, requireNotNull(stats.dtP95Ms()), 1e-9)
    }

    @Test
    fun medianOfAnEvenNumberOfGapsIsTheMiddleAverage() {
        val stats = ProbeStats()
        listOf(0.0, 10.0, 30.0).forEach(stats::onEvent)
        assertEquals(15.0, requireNotNull(stats.dtMedianMs()), 1e-9)
    }

    @Test
    fun deliveriesAndEventsAreCountedSeparately() {
        val stats = ProbeStats()
        stats.onDelivery()
        stats.onDelivery()
        repeat(5) { stats.onEvent(it.toDouble()) }
        stats.onEvent(Double.NaN)
        assertEquals(2, stats.deliveries)
        assertEquals(5, stats.events)
    }
}
