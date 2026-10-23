package pl.thelpy.wear.sensing

import java.time.Duration
import java.time.Instant

/**
 * Watchdog of one tracker (W-010), pure: the caller feeds it the times of data and asks it at intervals what to do.
 * No data for [noDataTimeout] (2 min) → [Verdict.RESTART] (set the tracker's listener again). At most [maxRestarts]
 * (3) restarts within any [restartWindow] (10 min): when one more would be needed, [Verdict.GIVE_UP] (report the
 * error) instead, once; once the oldest restart is out of the window a restart is allowed again (and a later
 * failure is reported again), and new data clears the error. Not thread-safe: [ManagedTrackers] uses it from one
 * coroutine.
 */
internal class TrackerWatchdog(
    private val noDataTimeout: Duration = NO_DATA_TIMEOUT,
    private val maxRestarts: Int = MAX_RESTARTS,
    private val restartWindow: Duration = RESTART_WINDOW,
) {
    private var lastActivity: Instant? = null
    private val restarts = ArrayDeque<Instant>()
    private var gaveUp = false

    /** The tracker was (re)started at [now]: the timeout counts from here. */
    fun onStarted(now: Instant) {
        lastActivity = now
    }

    /** Data arrived at [now]. */
    fun onData(now: Instant) {
        lastActivity = now
        gaveUp = false
    }

    /** What to do at [now]. [Verdict.RESTART] is recorded as a restart at [now]. */
    fun check(now: Instant): Verdict {
        val since = lastActivity
        return when {
            since == null || Duration.between(since, now) < noDataTimeout -> {
                Verdict.OK
            }

            restartsWithin(now) < maxRestarts -> {
                restarts.addLast(now)
                lastActivity = now
                gaveUp = false
                Verdict.RESTART
            }

            gaveUp -> {
                Verdict.FAILED
            }

            else -> {
                gaveUp = true
                Verdict.GIVE_UP
            }
        }
    }

    /** Restarts in the window ending at [now] (older ones are forgotten). */
    private fun restartsWithin(now: Instant): Int {
        while (restarts.isNotEmpty() && Duration.between(restarts.first(), now) >= restartWindow) {
            restarts.removeFirst()
        }
        return restarts.size
    }

    enum class Verdict {
        /** Data is flowing (or the timeout has not passed yet). */
        OK,

        /** Re-set the tracker's listener. */
        RESTART,

        /** Restarts used up: report the tracker as failed (returned once per failure). */
        GIVE_UP,

        /** Still failed, already reported; wait until a restart is allowed again. */
        FAILED,
    }

    companion object {
        val NO_DATA_TIMEOUT: Duration = Duration.ofMinutes(2)
        const val MAX_RESTARTS: Int = 3
        val RESTART_WINDOW: Duration = Duration.ofMinutes(10)
    }
}
