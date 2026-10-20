package pl.thelpy.core.sensing

import pl.thelpy.core.model.IbiSample
import java.time.Instant
import kotlin.math.abs

/**
 * IBI cleaning (SPEC §10.3 step 1). A beat is accepted when
 * - the watch marked it OK (`status == 0`),
 * - `ms` is within `minIbiMs..maxIbiMs`, and
 * - it differs by at most `maxRelativeChange` from the previous accepted beat.
 *
 * The first in-range beat, a beat after [SignalPipelineParams.referenceTimeout] without accepted beats, and a beat
 * after [SignalPipelineParams.maxConsecutiveRejections] jump rejections in a row start a new reference.
 */
public class IbiCleaner(
    private val params: SignalPipelineParams = SignalPipelineParams(),
) {
    /** `result[i]` tells whether `samples[i]` is accepted. [samples] must be sorted by timestamp. */
    public fun accepted(samples: List<IbiSample>): BooleanArray {
        val result = BooleanArray(samples.size)
        val timeoutMillis = params.referenceTimeout.toMillis()
        var hasReference = false
        var referenceMs = 0
        var referenceTs = 0L
        var jumpRejections = 0
        for (i in samples.indices) {
            val sample = samples[i]
            val ts = sample.ts.toEpochMilli()
            if (sample.status != IBI_STATUS_OK || sample.ms !in params.minIbiMs..params.maxIbiMs) continue
            val fresh = hasReference && ts - referenceTs <= timeoutMillis
            val accept =
                !fresh ||
                    jumpRejections >= params.maxConsecutiveRejections ||
                    abs(sample.ms - referenceMs) <= params.maxRelativeChange * referenceMs
            if (accept) {
                result[i] = true
                hasReference = true
                referenceMs = sample.ms
                referenceTs = ts
                jumpRejections = 0
            } else {
                jumpRejections++
            }
        }
        return result
    }

    /** Only the accepted beats of [samples] (sorted by timestamp), in order. */
    public fun clean(samples: List<IbiSample>): List<IbiSample> {
        val sorted = samples.sortedByTimestamp()
        val accepted = accepted(sorted)
        return sorted.filterIndexed { index, _ -> accepted[index] }
    }

    public companion object {
        /** `IbiSample.status` of a beat the watch considers valid. */
        public const val IBI_STATUS_OK: Int = 0
    }
}

/** This list if already sorted by [timestamp] (no copy), otherwise a stably sorted copy. */
internal inline fun <T> List<T>.sortedByTimestamp(crossinline timestamp: (T) -> Instant): List<T> {
    for (i in 1 until size) {
        if (timestamp(this[i]).isBefore(timestamp(this[i - 1]))) return sortedBy { timestamp(it) }
    }
    return this
}

internal fun List<IbiSample>.sortedByTimestamp(): List<IbiSample> = sortedByTimestamp { it.ts }
