package pl.thelpy.wear.arousal.engine

/*
 * The arousal engine's second-order sections (scipy 1.18.1, numpy 2.5.4), copied digit for digit from
 * golden/constants.json: the gravity low-pass of the linear acceleration and the PPG band-pass of the beat detector.
 */

/**
 * A cascade of second-order sections (rows b0 b1 b2 a0 a1 a2) with its steady-state initial conditions
 * (sosfilt_zi).
 * [causal] runs the one-pass direct form II transposed filter of scipy's sosfilt, as sensor_features._causal_filter.
 */
internal class SosFilter(
    private val sos: Array<DoubleArray>,
    private val zi: Array<DoubleArray>,
) {
    /**
     * sensor_features._causal_filter on x[from until to]: state = zi * x[from], then scipy
     * sosfilt. Returns a new array.
     */
    fun causal(
        x: DoubleArray,
        from: Int = 0,
        to: Int = x.size,
    ): DoubleArray {
        val n = to - from
        if (n <= 0) return DoubleArray(0)
        val first = x[from]
        val state = Array(sos.size) { s -> DoubleArray(2) { k -> zi[s][k] * first } }
        val out = DoubleArray(n)
        for (i in 0 until n) {
            var xc = x[from + i]
            for (s in sos.indices) {
                val row = sos[s]
                val z = state[s]
                val xn = row[B0] * xc + z[0]
                z[0] = row[B1] * xc - row[A1] * xn + z[1]
                z[1] = row[B2] * xc - row[A2] * xn
                xc = xn
            }
            out[i] = xc
        }
        return out
    }

    companion object {
        /** Column of each coefficient in a section row (b0 b1 b2 a0 a1 a2). */
        private const val B0 = 0
        private const val B1 = 1
        private const val B2 = 2
        private const val A1 = 4
        private const val A2 = 5

        /** Sections of scipy.signal.butter(2, 0.3, btype='low', fs=50, output='sos') (golden/constants.json). */
        internal val SOS_GRAVITY: Array<DoubleArray> =
            arrayOf(
                doubleArrayOf(
                    0.00034604133763910385,
                    0.0006920826752782077,
                    0.00034604133763910385,
                    1.0,
                    -1.9466975407561833,
                    0.9480817061067397,
                ),
            )

        /** Steady-state initial conditions of the gravity sections (sosfilt_zi). */
        internal val SOS_GRAVITY_ZI: Array<DoubleArray> =
            arrayOf(
                doubleArrayOf(
                    0.9996539586623651,
                    -0.9477356647691043,
                ),
            )

        /**
         * Sections of scipy.signal.butter(3, (0.7, 3.5), btype='bandpass', fs=25, output='sos'), from the golden
         * constants.
         */
        internal val SOS_PPG: Array<DoubleArray> =
            arrayOf(
                doubleArrayOf(
                    0.024100207997821227,
                    0.048200415995642454,
                    0.024100207997821227,
                    1.0,
                    -1.3463285764531159,
                    0.46291232890771505,
                ),
                doubleArrayOf(
                    1.0,
                    0.0,
                    -1.0,
                    1.0,
                    -1.0554678171835163,
                    0.5824223004450184,
                ),
                doubleArrayOf(
                    1.0,
                    -2.0,
                    1.0,
                    1.0,
                    -1.84546581482015,
                    0.8775638304248057,
                ),
            )

        /** Steady-state initial conditions of the PPG sections (sosfilt_zi). */
        internal val SOS_PPG_ZI: Array<DoubleArray> =
            arrayOf(
                doubleArrayOf(
                    0.8027802960314684,
                    -0.3586729718507625,
                ),
                doubleArrayOf(
                    -0.8268805040292897,
                    -0.8268805040292897,
                ),
                doubleArrayOf(
                    -0.0,
                    0.0,
                ),
            )

        /** The gravity low-pass of the linear acceleration: butter(2, 0.3, 'low', fs=50) with sosfilt_zi. */
        internal val GRAVITY_LOWPASS: SosFilter = SosFilter(SOS_GRAVITY, SOS_GRAVITY_ZI)

        /** The PPG band-pass of the beat detector: butter(3, (0.7, 3.5), 'bandpass', fs=25) with sosfilt_zi. */
        internal val PPG_BANDPASS: SosFilter = SosFilter(SOS_PPG, SOS_PPG_ZI)
    }
}
