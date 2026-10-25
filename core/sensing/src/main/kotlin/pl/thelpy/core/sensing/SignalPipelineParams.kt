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
    /** Minimum share of the window covered by accepted beats (sum of accepted intervals / window length). */
    val minAcceptedRatio: Double = 0.7,
    /**
     * Maximum accelerometer variance (as sent by the watch, (m/s²)², the window's largest one-second value) for a
     * window to count. 30.0 (D-089): the Galaxy Watch 8 motion value is very sensitive, ordinary activity including
     * walks passes (awake median ≈ 6–10, 75th percentile ≈ 17–31 on the first recordings), only sport is excluded;
     * windows above ≈ 4 sometimes carry artefacts (D-087).
     */
    val motionThreshold: Double = 30.0,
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
    }

    public companion object {
        public val DEFAULT_REFERENCE_TIMEOUT: Duration = Duration.ofSeconds(10)
        public val DEFAULT_WINDOW_LENGTH: Duration = Duration.ofSeconds(60)
        public val DEFAULT_WINDOW_STEP: Duration = Duration.ofSeconds(30)
    }
}
