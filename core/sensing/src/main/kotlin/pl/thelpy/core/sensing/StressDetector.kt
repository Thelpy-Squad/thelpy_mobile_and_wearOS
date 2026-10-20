package pl.thelpy.core.sensing

import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.SensorWindow

/**
 * Stress detection (SPEC §10.3 steps 3–4). Implementations must be pure and deterministic (no clock, no randomness,
 * no I/O) and use explicit thresholds — no AI/ML (CLAUDE.md). Rate limiting, quiet hours and the learning period are
 * applied by `:core:data`, not here.
 *
 * Any implementation must pass the golden tests in `src/test/resources/golden/` (see the module README). The app
 * binds the implementation in `:core:data`.
 */
public interface StressDetector {
    /** Stored in `Moment.detectorVersion`; change it whenever the detection behaviour changes. */
    public val version: String

    /**
     * Personal baseline from [history] (any order; invalid windows are ignored). `null` when there is not enough
     * valid data. The caller picks the history: the learning period first, later a rolling 14 days.
     */
    public fun computeBaseline(history: List<SensorWindow>): Baseline?

    /**
     * Candidates in [windows] (any order) relative to [baseline], sorted by start. Each episode yields one candidate;
     * the caller deduplicates candidates when it passes overlapping window ranges in successive calls.
     */
    public fun detect(
        windows: List<SensorWindow>,
        baseline: Baseline,
    ): List<MomentCandidate>
}
