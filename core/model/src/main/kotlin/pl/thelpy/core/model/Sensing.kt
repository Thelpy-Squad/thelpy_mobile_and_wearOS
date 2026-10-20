package pl.thelpy.core.model

import java.time.Instant

/*
 * Sensing pipeline results (SPEC §10.3). All of them are private data: they stay on the phone and have no remote
 * implementation (SPEC §7.1). Only the count of moments per part of day ([MomentBucket]) is ever uploaded.
 */

/**
 * One analysis window of watch data (SPEC §10.3 step 2, Room table `sensor_window`): 60 s long, a new one every 30 s.
 *
 * Values are `null` when the window has no data to compute them from; such a window is never [valid].
 */
public data class SensorWindow(
    /** Inclusive start; the window covers `[windowStart, windowStart + 60 s)`. */
    val windowStart: Instant,
    /** Root mean square of successive differences of the accepted inter-beat intervals, in ms. */
    val rmssd: Double?,
    /** Mean heart rate of the accepted inter-beat intervals, in beats per minute. */
    val meanHr: Double?,
    /** Median EDA level, `null` when the watch sent no EDA samples for the window. */
    val edaLevel: Double?,
    /** Maximum accelerometer variance in the window. */
    val motion: Double?,
    /** Enough clean beats and no significant motion; only valid windows feed the baseline and the detector. */
    val valid: Boolean,
)

/** Personal resting reference (SPEC §10.3 step 3, Room table `baseline`): median and MAD of valid windows. */
public data class Baseline(
    val computedAt: Instant,
    val rmssdMedian: Double,
    val rmssdMad: Double,
    val hrMedian: Double,
    val hrMad: Double,
    /** Number of distinct days (Europe/Warsaw) that contributed at least one valid window. */
    val daysOfData: Int,
)

/**
 * A possible stress moment found by a `StressDetector` (SPEC §10.3 step 4). `:core:data` decides whether it becomes
 * a [Moment] and whether the patient is notified (rate limiting, quiet hours, learning period).
 */
public data class MomentCandidate(
    /** Start of the first window of the episode; becomes [Moment.startedAt]. */
    val startedAt: Instant,
    /** End of the last window of the episode. */
    val endedAt: Instant,
    /** Implementation-defined confidence in `0.0..1.0`; informative only, never shown as an alarm. */
    val confidence: Double,
    /** `StressDetector.version` that produced this candidate; becomes [Moment.detectorVersion]. */
    val detectorVersion: String,
) {
    init {
        require(!endedAt.isBefore(startedAt)) { "endedAt must not be before startedAt" }
        require(confidence in 0.0..1.0) { "confidence must be in 0..1" }
    }
}
