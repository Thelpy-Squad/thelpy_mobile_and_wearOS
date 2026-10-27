package pl.thelpy.core.sensing

import java.time.Duration

/**
 * Parameters of the signal pipeline (SPEC §10.3 steps 1–2). Defaults follow the SPEC; values the SPEC leaves open
 * ([maxConsecutiveRejections], [referenceTimeout], [motionThreshold]) are placeholders for the algorithm team.
 */
public data class SignalPipelineParams(
    /** Inter-beat intervals outside `minIbiMs..maxIbiMs` are artefacts. */
    val minIbiMs: Int = 300,
    val maxIbiMs: Int = 2000,
    /** A beat differing by more than this fraction from the previous accepted beat is an artefact. */
    val maxRelativeChange: Double = 0.2,
    /**
     * After this many beats in a row were rejected only because of [maxRelativeChange], the next in-range beat is
     * accepted as the new reference (so one wrong reference beat cannot reject the rest of the recording).
     */
    val maxConsecutiveRejections: Int = 5,
    /** If the previous accepted beat is older than this (watch off, gap), the next in-range beat is accepted. */
    val referenceTimeout: Duration = DEFAULT_REFERENCE_TIMEOUT,
    val windowLength: Duration = DEFAULT_WINDOW_LENGTH,
    val windowStep: Duration = DEFAULT_WINDOW_STEP,
    /**
     * Minimum share of the window covered by accepted beats (sum of accepted intervals / window length). 0.5 (D-094):
     * at least 30 s of clean beats per minute, the usual minimum for ultra-short RMSSD; by day the Galaxy Watch 8 marks
     * most beats unreliable, and 0.7 left about 5 % of daytime windows.
     */
    val minAcceptedRatio: Double = 0.5,
    /**
     * Maximum window motion for a window to count: the [motionPercentile] of its one-second accelerometer variances
     * (as sent by the watch, (m/s²)²). 10.0 with the 90th percentile (D-093): ordinary activity including walks passes,
     * a window with more than ~6 s of strong movement (sport) does not (per-second motion on the Galaxy Watch 8 by day:
     * median 0.01, 99th percentile ≈ 17).
     */
    val motionThreshold: Double = 10.0,
    /** Percentile of the per-second motion values that stands for the window (0.9: robust to a few sharp seconds). */
    val motionPercentile: Double = 0.9,
) {
    init {
        require(minIbiMs in 1..maxIbiMs) { "minIbiMs must be in 1..maxIbiMs" }
        require(maxRelativeChange > 0.0) { "maxRelativeChange must be > 0" }
        require(maxConsecutiveRejections >= 0) { "maxConsecutiveRejections must be >= 0" }
        require(!referenceTimeout.isNegative && !referenceTimeout.isZero) { "referenceTimeout must be > 0" }
        require(!windowStep.isNegative && !windowStep.isZero) { "windowStep must be > 0" }
        require(windowLength >= windowStep) { "windowLength must be >= windowStep" }
        require(minAcceptedRatio in 0.0..1.0) { "minAcceptedRatio must be in 0..1" }
        require(motionThreshold >= 0.0) { "motionThreshold must be >= 0" }
        require(motionPercentile > 0.0 && motionPercentile <= 1.0) { "motionPercentile must be in (0, 1]" }
    }

    public companion object {
        public val DEFAULT_REFERENCE_TIMEOUT: Duration = Duration.ofSeconds(10)
        public val DEFAULT_WINDOW_LENGTH: Duration = Duration.ofSeconds(60)
        public val DEFAULT_WINDOW_STEP: Duration = Duration.ofSeconds(30)
    }
}
