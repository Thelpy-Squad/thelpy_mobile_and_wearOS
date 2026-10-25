package pl.thelpy.app.debug.export

import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample

/**
 * Debug CSV export of the raw watch samples (D-090), as the phone stores them: one file per kind, `ts` in UTC
 * ISO-8601 (beats of one heart rate data point share it, in arrival order), numbers with `.`, oldest first.
 * `ibi_ms` + `status` (Samsung IBI status, 0 = ok) per beat; EDA value per sample; motion = variance of |a| in
 * (m/s²)² over one second, computed on the watch from the 25 Hz accelerometer.
 */
internal object RawSampleCsv {
    const val IBI_HEADER: String = "ts,ibi_ms,status"
    const val EDA_HEADER: String = "ts,value"
    const val MOTION_HEADER: String = "ts,variance"

    fun header(
        kind: Kind,
        out: Appendable,
    ) {
        val header =
            when (kind) {
                Kind.IBI -> IBI_HEADER
                Kind.EDA -> EDA_HEADER
                Kind.MOTION -> MOTION_HEADER
            }
        out.append(header).append(NEWLINE)
    }

    fun writeIbi(
        samples: Iterable<IbiSample>,
        out: Appendable,
    ) {
        samples.forEach {
            out
                .append(it.ts.toString())
                .append(SEPARATOR)
                .append(it.ms.toString())
                .append(SEPARATOR)
                .append(it.status.toString())
                .append(NEWLINE)
        }
    }

    fun writeEda(
        samples: Iterable<EdaSample>,
        out: Appendable,
    ) {
        samples.forEach {
            out
                .append(it.ts.toString())
                .append(SEPARATOR)
                .append(it.value.toString())
                .append(NEWLINE)
        }
    }

    fun writeMotion(
        samples: Iterable<MotionSample>,
        out: Appendable,
    ) {
        samples.forEach {
            out
                .append(it.ts.toString())
                .append(SEPARATOR)
                .append(it.variance.toString())
                .append(NEWLINE)
        }
    }

    /** One file per kind: `thelpy-sensor-<fileStem>-<time>.csv`. */
    enum class Kind(
        val fileStem: String,
    ) {
        IBI("ibi"),
        EDA("eda"),
        MOTION("motion"),
    }

    private const val SEPARATOR = ','
    private const val NEWLINE = '\n'
}
