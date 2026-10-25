package pl.thelpy.wear.sensing

import java.time.Duration

/**
 * When to ask the Samsung trackers to deliver what they buffered (D-085). With the screen off the SDK holds heart rate
 * and EDA points back and keeps only about 35 of them (≈ 35 s at 1 Hz); the rest is lost unless the screen turns on.
 * The accelerometer keeps delivering every ~12 s, so each delivery may trigger a flush, at most once per [interval].
 * Times are monotonic milliseconds (`SystemClock.elapsedRealtime()`), which keep counting in deep sleep.
 */
internal class TrackerFlushThrottle(
    private val interval: Duration = FLUSH_INTERVAL,
) {
    private var lastFlushMs: Long? = null

    /** `true` (and recorded as a flush) when the last flush was at least [interval] before [nowMs], or never. */
    @Synchronized
    fun shouldFlush(nowMs: Long): Boolean {
        val last = lastFlushMs
        if (last != null && nowMs - last < interval.toMillis()) return false
        lastFlushMs = nowMs
        return true
    }

    @Synchronized
    fun reset() {
        lastFlushMs = null
    }

    companion object {
        /** Well below the ~35 s the SDK buffers, above nothing: each ~12 s accelerometer delivery may flush. */
        val FLUSH_INTERVAL: Duration = Duration.ofSeconds(10)
    }
}
