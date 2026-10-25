package pl.thelpy.core.data.sensing

import pl.thelpy.core.model.IbiSample

/**
 * Per-beat timestamps (D-092). The watch stamps every interval of one heart-rate data point with the data point's
 * time, and a data point carries all beats since the previous one: about 12 s of beats with the screen off (W-010
 * flush), up to 10 minutes before that fix. Stored as they come, a whole run lands in one or two windows and the rest
 * look empty. A run of equal timestamps ends at that time, so going backwards each beat ends where the next one
 * starts: `ts_i = ts − (ms_{i+1} + … + ms_last)`. Order and statuses are kept; a single beat is unchanged.
 *
 * Intervals outside `0..[MAX_SHIFT_MS]` (artefacts) move the earlier beats by at most that much.
 */
internal object BeatTimeline {
    const val MAX_SHIFT_MS: Long = 3_000L

    fun rebuild(ibi: List<IbiSample>): List<IbiSample> {
        val result = ArrayList<IbiSample>(ibi.size)
        var start = 0
        while (start < ibi.size) {
            val ts = ibi[start].ts
            var end = start + 1
            while (end < ibi.size && ibi[end].ts == ts) end++
            var offsetMs = 0L
            val run = ArrayList<IbiSample>(end - start)
            for (i in end - 1 downTo start) {
                run += ibi[i].copy(ts = ts.minusMillis(offsetMs))
                offsetMs += ibi[i].ms.toLong().coerceIn(0L, MAX_SHIFT_MS)
            }
            run.reverse()
            result += run
            start = end
        }
        return result
    }
}
