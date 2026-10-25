package pl.thelpy.core.sensing

import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorWindow
import java.time.Instant
import kotlin.math.sqrt

/**
 * Signal pipeline (SPEC §10.3 steps 1–2): cleans inter-beat intervals and cuts the signals into overlapping windows.
 * Pure and deterministic: the same input always yields the same windows.
 *
 * Window starts are aligned to multiples of [SignalPipelineParams.windowStep] since the epoch, so processing the
 * data in chunks gives the same windows as processing it at once. A beat belongs to the window that contains its
 * timestamp (`[windowStart, windowStart + windowLength)`).
 *
 * Per window:
 * - `rmssd`: RMS of successive differences of consecutive accepted beats in the window (`null` with < 2 beats),
 * - `meanHr`: `60 000 / mean accepted interval` in bpm (`null` without accepted beats),
 * - `motion`: [SignalPipelineParams.motionPercentile] (90th) percentile of the per-second motion variances, so a few
 *   seconds of a sharp movement do not reject the whole minute (D-093); `edaLevel`: median EDA (each `null` without
 *   samples),
 * - `valid`: accepted beats cover ≥ `minAcceptedRatio` of the window, `rmssd` exists and
 *   `motion ≤ motionThreshold` (a window without motion data is not valid: rest cannot be confirmed).
 */
public class SignalPipeline(
    public val params: SignalPipelineParams = SignalPipelineParams(),
) {
    private val cleaner = IbiCleaner(params)
    private val stepMillis = params.windowStep.toMillis()
    private val lengthMillis = params.windowLength.toMillis()

    /** Accepted beats of [ibi], sorted by timestamp. */
    public fun clean(ibi: List<IbiSample>): List<IbiSample> = cleaner.clean(ibi)

    /**
     * Windows starting at or after [from] (rounded up to the step grid) and ending at or before [until]. Windows
     * without any IBI sample (watch off, no data) are skipped. Samples before [from] still serve as the cleaning
     * reference, so pass a little history (e.g. one window) when processing incrementally.
     */
    public fun windows(
        ibi: List<IbiSample>,
        eda: List<EdaSample>,
        motion: List<MotionSample>,
        from: Instant,
        until: Instant,
    ): List<SensorWindow> {
        val beats = ibi.sortedByTimestamp()
        val accepted = cleaner.accepted(beats)
        val ibiTs = LongArray(beats.size) { beats[it].ts.toEpochMilli() }
        val ibiMs = IntArray(beats.size) { beats[it].ms }
        val edaSorted = eda.sortedByTimestamp { it.ts }
        val edaTs = LongArray(edaSorted.size) { edaSorted[it].ts.toEpochMilli() }
        val edaValues = DoubleArray(edaSorted.size) { edaSorted[it].value.toDouble() }
        val motionSorted = motion.sortedByTimestamp { it.ts }
        val motionTs = LongArray(motionSorted.size) { motionSorted[it].ts.toEpochMilli() }
        val motionValues = DoubleArray(motionSorted.size) { motionSorted[it].variance.toDouble() }

        val result = ArrayList<SensorWindow>()
        val untilMillis = until.toEpochMilli()
        var scratch = DoubleArray(0)
        var start = alignUp(from.toEpochMilli())
        while (start + lengthMillis <= untilMillis) {
            val end = start + lengthMillis
            val lo = lowerBound(ibiTs, start)
            val hi = lowerBound(ibiTs, end)
            if (hi > lo) {
                val edaLo = lowerBound(edaTs, start)
                val edaHi = lowerBound(edaTs, end)
                if (scratch.size < edaHi - edaLo) scratch = DoubleArray(edaHi - edaLo)
                edaValues.copyInto(scratch, destinationOffset = 0, startIndex = edaLo, endIndex = edaHi)
                result += window(start, lo, hi, ibiMs, accepted, scratch, edaHi - edaLo, motionTs, motionValues)
            }
            start += stepMillis
        }
        return result
    }

    /** All complete windows covered by the IBI samples (from the first beat's window to the last beat). */
    public fun windows(
        ibi: List<IbiSample>,
        eda: List<EdaSample>,
        motion: List<MotionSample>,
    ): List<SensorWindow> {
        if (ibi.isEmpty()) return emptyList()
        val first = ibi.minOf { it.ts }
        val last = ibi.maxOf { it.ts }
        return windows(ibi, eda, motion, from = alignDown(first), until = last.plusMillis(1))
    }

    /** Start of the step-grid window at or before [instant]. */
    public fun alignDown(instant: Instant): Instant = Instant.ofEpochMilli(alignDown(instant.toEpochMilli()))

    @Suppress("LongParameterList")
    private fun window(
        start: Long,
        lo: Int,
        hi: Int,
        ibiMs: IntArray,
        accepted: BooleanArray,
        eda: DoubleArray,
        edaCount: Int,
        motionTs: LongArray,
        motionValues: DoubleArray,
    ): SensorWindow {
        var count = 0
        var sumMs = 0L
        var sumSquaredDiffs = 0.0
        var diffs = 0
        var previous = -1
        for (i in lo until hi) {
            if (!accepted[i]) continue
            count++
            sumMs += ibiMs[i]
            if (previous >= 0) {
                val diff = (ibiMs[i] - previous).toDouble()
                sumSquaredDiffs += diff * diff
                diffs++
            }
            previous = ibiMs[i]
        }
        val rmssd = if (diffs > 0) sqrt(sumSquaredDiffs / diffs) else null
        val meanHr = if (count > 0) MILLIS_PER_MINUTE * count / sumMs else null
        val acceptedRatio = minOf(1.0, sumMs.toDouble() / lengthMillis)

        val motionLo = lowerBound(motionTs, start)
        val motionHi = lowerBound(motionTs, start + lengthMillis)
        val motionCount = motionHi - motionLo
        val motion =
            if (motionCount == 0) {
                null
            } else {
                Stats.percentileInPlace(motionValues.copyOfRange(motionLo, motionHi), params.motionPercentile)
            }

        val edaLevel = if (edaCount > 0) Stats.medianInPlace(eda, edaCount) else null
        val valid =
            rmssd != null &&
                acceptedRatio >= params.minAcceptedRatio &&
                motion != null &&
                motion <= params.motionThreshold
        return SensorWindow(
            windowStart = Instant.ofEpochMilli(start),
            rmssd = rmssd,
            meanHr = meanHr,
            edaLevel = edaLevel,
            motion = motion,
            valid = valid,
        )
    }

    private fun alignDown(millis: Long): Long = Math.floorDiv(millis, stepMillis) * stepMillis

    private fun alignUp(millis: Long): Long = -Math.floorDiv(-millis, stepMillis) * stepMillis

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000.0

        /** First index whose value is ≥ [key] in a sorted array. */
        fun lowerBound(
            sorted: LongArray,
            key: Long,
        ): Int {
            var low = 0
            var high = sorted.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (sorted[mid] < key) low = mid + 1 else high = mid
            }
            return low
        }
    }
}
