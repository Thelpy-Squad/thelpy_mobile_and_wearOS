package pl.thelpy.wear.debug

import pl.thelpy.wear.sensing.SampleCounter
import pl.thelpy.wear.sensing.TrackerKind
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug builds only: readings per tracker and minute of [clock], for "samples/min" on the status screen (W-011).
 * [perMinute] gives the last complete minute (0 when a tracker sent nothing then). Counts only, never values.
 */
@Singleton
internal class DebugSampleRates
    @Inject
    constructor(
        private val clock: Clock,
    ) : SampleCounter {
        private val lock = Any()
        private var minute: Long = NO_MINUTE
        private var current = IntArray(TrackerKind.entries.size)
        private var previous = IntArray(TrackerKind.entries.size)

        override fun count(kind: TrackerKind) {
            synchronized(lock) {
                rollTo(currentMinute())
                current[kind.ordinal]++
            }
        }

        /** Readings of each tracker in the last complete minute. */
        fun perMinute(): Map<TrackerKind, Int> =
            synchronized(lock) {
                rollTo(currentMinute())
                TrackerKind.entries.associateWith { previous[it.ordinal] }
            }

        private fun currentMinute(): Long = Math.floorDiv(clock.millis(), MILLIS_PER_MINUTE)

        private fun rollTo(now: Long) {
            if (now == minute) return
            previous = if (minute != NO_MINUTE && now == minute + 1) current else IntArray(TrackerKind.entries.size)
            current = IntArray(TrackerKind.entries.size)
            minute = now
        }

        private companion object {
            const val MILLIS_PER_MINUTE = 60_000L
            const val NO_MINUTE = Long.MIN_VALUE
        }
    }
