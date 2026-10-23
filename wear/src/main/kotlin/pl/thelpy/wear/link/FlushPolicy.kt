package pl.thelpy.wear.link

import java.time.Duration
import java.time.Instant

/** Why the outbox is looked at. */
internal enum class FlushTrigger {
    /** A batch was closed (sample arrival) or the service's coarse safety loop ticked. */
    CHECK,

    /** "Oznacz moment": the mark goes at once and takes the pending batches with it. */
    MOMENT_MARKED,

    /** The app or its status screen was opened. */
    SCREEN_OPENED,
}

/** What the policy needs to know about the outbox and the link. */
internal data class FlushState(
    /** Start of the oldest pending batch's data, `null` when no batch waits. */
    val oldestPendingWindowStart: Instant?,
    /** A mark waits because no phone was nearby when it was made. */
    val hasPendingMarks: Boolean,
    /** Last flush that reached a nearby phone, `null` since process start. */
    val lastFlushAt: Instant?,
)

/**
 * When to send (M9 brief §4), pure: always on a moment mark or when a screen opens; otherwise when the oldest pending
 * data is at least the send interval old (5 batches of 60 s at the 5-minute mark), or a queued mark waits, but not
 * sooner than one interval after the last flush, so batches without an ack are resent on the next interval rather
 * than on every check. No exact alarms: callers check on batch close and on a coarse loop. Whatever the trigger, a
 * flush skips batches sent less than one interval ago (their ack may still be on the way; [PhoneLink]).
 */
internal object FlushPolicy {
    fun shouldFlush(
        trigger: FlushTrigger,
        state: FlushState,
        now: Instant,
        interval: Duration,
    ): Boolean =
        when (trigger) {
            FlushTrigger.MOMENT_MARKED, FlushTrigger.SCREEN_OPENED -> true
            FlushTrigger.CHECK -> state.lastFlushAt.isAtLeast(interval, now) && state.hasSomethingDue(now, interval)
        }

    private fun FlushState.hasSomethingDue(
        now: Instant,
        interval: Duration,
    ): Boolean =
        hasPendingMarks || (oldestPendingWindowStart != null && oldestPendingWindowStart.isAtLeast(interval, now))

    /** `null` (never) or at least [interval] before [now]. */
    private fun Instant?.isAtLeast(
        interval: Duration,
        now: Instant,
    ): Boolean = this == null || !now.isBefore(plus(interval))
}
