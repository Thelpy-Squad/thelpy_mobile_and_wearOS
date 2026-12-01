package pl.thelpy.wear.arousal.engine

/*
 * scipy.signal.find_peaks with a distance and a prominence, in the reference's three stages: local maxima, the
 * distance selection, then the prominence. Pure: no Android types, no I/O.
 */

/** scipy.signal.find_peaks(x, distance, prominence) on x[from until to], as the PPG beat detector uses it. */
internal object FindPeaks {
    /**
     * Peak indices relative to [from], ascending. A plateau counts once, at its midpoint. Among peaks closer than
     * [distance] the highest survives, and ties in height go to the later one (scipy's stable argsort).
     */
    fun find(
        x: DoubleArray,
        distance: Int,
        minProminence: Double,
        from: Int = 0,
        to: Int = x.size,
    ): IntArray {
        require(distance >= 1) { "distance must be at least 1, was $distance" }
        val y = x.copyOfRange(from, to)
        val spaced = selectByDistance(localMaxima(y), y, distance)
        return spaced.filter { prominence(y, it) >= minProminence }.toIntArray()
    }

    /** scipy's _local_maxima_1d: a rise followed by a fall, plateaus reported at their midpoint. */
    private fun localMaxima(x: DoubleArray): IntArray {
        val peaks = IntArray(x.size)
        var count = 0
        val imax = x.size - 1
        var i = 1
        while (i < imax) {
            if (x[i - 1] < x[i]) {
                var ahead = i + 1
                while (ahead < imax && x[ahead] == x[i]) ahead++
                if (x[ahead] < x[i]) {
                    peaks[count] = (i + ahead - 1) / 2
                    count++
                    i = ahead
                }
            }
            i++
        }
        return peaks.copyOf(count)
    }

    /** scipy's _select_by_peak_distance: the highest peaks first; each one removes the peaks within [distance]. */
    private fun selectByDistance(
        peaks: IntArray,
        x: DoubleArray,
        distance: Int,
    ): IntArray {
        val keep = BooleanArray(peaks.size) { true }
        val byHeight = peaks.indices.sortedWith { a, b -> compareHeights(x[peaks[a]], x[peaks[b]]) }
        for (j in byHeight.asReversed()) {
            if (!keep[j]) continue
            var k = j - 1
            while (k >= 0 && peaks[j] - peaks[k] < distance) {
                keep[k] = false
                k--
            }
            k = j + 1
            while (k < peaks.size && peaks[k] - peaks[j] < distance) {
                keep[k] = false
                k++
            }
        }
        return peaks.filterIndexed { i, _ -> keep[i] }.toIntArray()
    }

    /** Numeric order with -0.0 equal to 0.0, as numpy's argsort has it (Double.compareTo would split them). */
    private fun compareHeights(
        a: Double,
        b: Double,
    ): Int =
        when {
            a < b -> -1
            a > b -> 1
            else -> 0
        }

    /** scipy's _peak_prominences over the whole array: the peak minus the higher of the two bases. */
    private fun prominence(
        x: DoubleArray,
        peak: Int,
    ): Double {
        var leftMin = x[peak]
        var i = peak
        while (i >= 0 && x[i] <= x[peak]) {
            if (x[i] < leftMin) leftMin = x[i]
            i--
        }
        var rightMin = x[peak]
        i = peak
        while (i < x.size && x[i] <= x[peak]) {
            if (x[i] < rightMin) rightMin = x[i]
            i++
        }
        return x[peak] - maxOf(leftMin, rightMin)
    }
}
