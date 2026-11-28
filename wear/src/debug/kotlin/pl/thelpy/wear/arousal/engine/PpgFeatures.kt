package pl.thelpy.wear.arousal.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/*
 * Beat features of one window, as sensor_features.ppg_features computes them causally: the green PPG on a 25 Hz grid,
 * band-passed per run of at least 10 s, its peaks as beats, and the valid inter-beat intervals of the pre segment.
 * Pure: no Android types, no I/O.
 */

/** The PPG features of a step's window: 7 keys, all NaN when the window has too little signal. */
internal object PpgFeatures {
    /** The grid of the PPG, 25 Hz (PPG_FS): one grid step is 1/25 s. */
    private const val PPG_STEP_S = 0.04

    /** A run of finite grid points is beat-detected only when it lasts at least 10 s (25 samples a second). */
    private const val MIN_RUN_SAMPLES = 250

    /** Peaks closer than round(0.33 s * 25) = 8 samples are one beat (PPG_PEAK_DISTANCE_S). */
    private const val PEAK_DISTANCE = 8

    /** A peak must stand out by half the std of the filtered run (PPG_PROMINENCE_STD). */
    private const val PROMINENCE_STD = 0.5

    /** The first 2 s of a run (round(2 s * 25) = 50 samples) are the filter's start-up: no beats there. */
    private const val WARMUP_SAMPLES = 50

    private const val IBI_MIN_MS = 300.0
    private const val IBI_MAX_MS = 1500.0

    /** An IBI must differ from the one before it by less than this share of that one. */
    private const val MAX_SUCCESSIVE_CHANGE = 0.3

    /** Successive IBIs further apart than this count for pNN50. */
    private const val PNN_MS = 50.0

    private const val MS_PER_MINUTE = 60_000.0

    private val KEYS =
        listOf(
            "ppg_hr_mean_pre",
            "ppg_hr_std_pre",
            "ppg_sdnn_pre",
            "ppg_rmssd_pre",
            "ppg_pnn50_pre",
            "ppg_valid_ibi_frac_pre",
            "ppg_n_beats_pre",
        )

    fun compute(
        buffer: RawBuffer,
        tMs: Long,
    ): Map<String, Double> {
        val rows = SensorRows.of(buffer.rows(RawStream.PPG, tMs - RawBuffer.WINDOW_MS, tMs))
        val beats = detectBeats(rows) ?: return KEYS.associateWith { Double.NaN }
        return beatFeatures(beats, tMs * NS_PER_MS)
    }

    /** The beats of a window: closing-beat stamps (ns), the IBI in ms that ends at each, and whether it is valid. */
    private class Beats(
        val tipNs: LongArray,
        val ibiMs: DoubleArray,
        val valid: BooleanArray,
    )

    /** Beats of every long-enough run of finite grid values; null when there is no such run. */
    private fun detectBeats(rows: SensorRows): Beats? {
        if (rows.size < 2) return null
        val grid = GridResample.resample(rows.tsNs, rows.columns, PPG_STEP_S)
        val runs = longRuns(grid)
        return if (runs.isEmpty()) null else combine(runs.map { beatsOfRun(grid, it) })
    }

    /** The runs of finite grid values that last at least [MIN_RUN_SAMPLES]. */
    private fun longRuns(grid: Resampled): List<IntRange> {
        val finite = BooleanArray(grid.gridNs.size) { grid.columns[0][it].isFinite() }
        return GridResample.runs(finite).filter { it.last - it.first + 1 >= MIN_RUN_SAMPLES }
    }

    /** The beats of several runs, in time order. */
    private fun combine(perRun: List<Beats>): Beats =
        Beats(
            tipNs = perRun.flatMap { it.tipNs.asList() }.toLongArray(),
            ibiMs = perRun.flatMap { it.ibiMs.asList() }.toDoubleArray(),
            valid = perRun.flatMap { it.valid.asList() }.toBooleanArray(),
        )

    /** One run: band-pass (causal), peaks with distance and prominence, the IBIs and their validity. */
    private fun beatsOfRun(
        grid: Resampled,
        run: IntRange,
    ): Beats {
        val y = SosFilter.PPG_BANDPASS.causal(grid.columns[0], run.first, run.last + 1)
        val prominence = PROMINENCE_STD * NpMath.std(y, 0)
        val peaks = FindPeaks.find(y, PEAK_DISTANCE, prominence).filter { it >= WARMUP_SAMPLES }
        val beatNs = LongArray(peaks.size) { grid.gridNs[run.first + peaks[it]] }
        val ibi = DoubleArray(max(beatNs.size - 1, 0)) { (beatNs[it + 1] - beatNs[it]).toDouble() / NS_PER_MS }
        val plausible = BooleanArray(ibi.size) { ibi[it] >= IBI_MIN_MS && ibi[it] <= IBI_MAX_MS }
        val steady =
            BooleanArray(ibi.size) {
                it == 0 || abs(ibi[it] - ibi[it - 1]) < MAX_SUCCESSIVE_CHANGE * ibi[max(it - 1, 0)]
            }
        return Beats(
            tipNs = LongArray(ibi.size) { beatNs[it + 1] },
            ibiMs = ibi,
            valid = BooleanArray(ibi.size) { plausible[it] && steady[it] },
        )
    }

    /** Heart rate and beat variability of the valid IBIs whose closing beat lies in the pre segment. */
    private fun beatFeatures(
        beats: Beats,
        tNs: Long,
    ): Map<String, Double> {
        val inPre =
            BooleanArray(beats.tipNs.size) {
                WindowSegment.PRE.contains(WindowSegment.relativeSeconds(beats.tipNs[it], tNs))
            }
        val beatsInPre = inPre.count { it }
        val good =
            beats.ibiMs.indices
                .filter { inPre[it] && beats.valid[it] }
                .map { beats.ibiMs[it] }
                .toDoubleArray()
        val hr = DoubleArray(good.size) { MS_PER_MINUTE / good[it] }
        val d = DoubleArray(max(good.size - 1, 0)) { good[it + 1] - good[it] }
        val hasDiffs = d.isNotEmpty()
        return mapOf(
            "ppg_hr_mean_pre" to NpMath.mean(hr),
            "ppg_hr_std_pre" to NpMath.std(hr, 0),
            "ppg_sdnn_pre" to NpMath.std(good, 1),
            "ppg_rmssd_pre" to if (hasDiffs) sqrt(NpMath.mean(DoubleArray(d.size) { d[it] * d[it] })) else Double.NaN,
            "ppg_pnn50_pre" to if (hasDiffs) d.count { abs(it) > PNN_MS }.toDouble() / d.size else Double.NaN,
            "ppg_valid_ibi_frac_pre" to if (beatsInPre > 0) good.size.toDouble() / beatsInPre else Double.NaN,
            "ppg_n_beats_pre" to good.size.toDouble(),
        )
    }
}
