package pl.thelpy.wear.probe

import kotlin.math.ceil

/**
 * Statistics of one probe measurement (debug only, samsungDebug): event timestamps, deliveries and per-channel values.
 * Pure Kotlin so the rules are unit-tested on the JVM ([ProbeStatsTest]). Not thread-safe: the probe calls it under
 * its lock.
 */
internal class ProbeStats {
    private val timestamps = mutableListOf<Double>()
    private val accumulators = LinkedHashMap<String, ChannelAccumulator>()
    private var deliveryCount = 0

    /** Listener callbacks so far; one Samsung delivery carries many data points. */
    val deliveries: Int
        get() = deliveryCount

    /** Events (data points) so far. */
    val events: Int
        get() = timestamps.size

    /** One listener callback. */
    fun onDelivery() {
        deliveryCount++
    }

    /** One event at [tsMs]. Non-finite timestamps are dropped; batches may arrive out of order. */
    fun onEvent(tsMs: Double) {
        if (tsMs.isFinite()) timestamps += tsMs
    }

    /** One value of [channel]; NaN and infinities are ignored. [histogram] also counts the value (status codes). */
    fun value(
        channel: String,
        v: Double,
        histogram: Boolean = false,
    ) {
        if (!v.isFinite()) return
        accumulators.getOrPut(channel) { ChannelAccumulator() }.add(v, histogram)
    }

    /** (events - 1) / span in seconds; null with fewer than two events or a zero span. */
    fun measuredHz(): Double? {
        if (timestamps.size < 2) return null
        val spanS = (timestamps.max() - timestamps.min()) / 1000.0
        return if (spanS > 0.0) (timestamps.size - 1) / spanS else null
    }

    /** Median of the gaps between consecutive events in time order, ms; null with fewer than two events. */
    fun dtMedianMs(): Double? {
        val gaps = gaps() ?: return null
        val mid = gaps.size / 2
        return if (gaps.size % 2 == 1) gaps[mid] else (gaps[mid - 1] + gaps[mid]) / 2.0
    }

    /** 95th percentile of the gaps by nearest rank (an observed gap), ms; null with fewer than two events. */
    fun dtP95Ms(): Double? {
        val gaps = gaps() ?: return null
        val rank = ceil(0.95 * gaps.size).toInt().coerceIn(1, gaps.size)
        return gaps[rank - 1]
    }

    /** Summary of every channel that received at least one finite value. */
    fun channels(): Map<String, ChannelStats> = accumulators.mapValues { (_, acc) -> acc.toStats() }

    private fun gaps(): List<Double>? {
        if (timestamps.size < 2) return null
        val sorted = timestamps.sorted()
        return List(sorted.size - 1) { sorted[it + 1] - sorted[it] }.sorted()
    }
}

/**
 * One channel's summary. [histogram] counts each value truncated to Long; it is present when any value of the channel
 * asked for it (status codes).
 */
internal data class ChannelStats(
    val min: Double,
    val max: Double,
    val mean: Double,
    val count: Int,
    val histogram: Map<Long, Int>?,
)

private class ChannelAccumulator {
    private var min = Double.POSITIVE_INFINITY
    private var max = Double.NEGATIVE_INFINITY
    private var sum = 0.0
    private var count = 0
    private var histogram: MutableMap<Long, Int>? = null

    fun add(
        v: Double,
        countInHistogram: Boolean,
    ) {
        min = minOf(min, v)
        max = maxOf(max, v)
        sum += v
        count++
        if (countInHistogram) {
            val counts = histogram ?: LinkedHashMap<Long, Int>().also { histogram = it }
            val key = v.toLong()
            counts[key] = (counts[key] ?: 0) + 1
        }
    }

    fun toStats(): ChannelStats = ChannelStats(min, max, sum / count, count, histogram?.toMap())
}
