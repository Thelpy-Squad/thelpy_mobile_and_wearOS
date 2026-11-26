package pl.thelpy.wear.batch

import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MotionSample
import pl.thelpy.wear.sensing.AccelReading
import pl.thelpy.wear.sensing.EdaReading
import pl.thelpy.wear.sensing.HrReading
import pl.thelpy.wear.sensing.ImuReading
import pl.thelpy.wear.sensing.PpgRawReading
import pl.thelpy.wear.sensing.PpgReading
import pl.thelpy.wear.sensing.ScalarReading
import pl.thelpy.wear.sensing.SensorReading

/**
 * The samples of the open 60 s window, mapped to the contract types as they arrive (M9 brief §3). Not thread-safe:
 * [BatchBuilder] guards it.
 */
internal class SampleBuffer {
    private val ibi = mutableListOf<IbiSample>()
    private val eda = mutableListOf<EdaSample>()
    private val accel = mutableListOf<AccelReading>()

    /** `true` when the window holds no sample (an HR data point without intervals adds none). */
    val isEmpty: Boolean get() = ibi.isEmpty() && eda.isEmpty() && accel.isEmpty()

    /**
     * Adds [reading]. A non-finite value (NaN, ±Infinity) is dropped here, for every flavor: the phone rejects a whole
     * batch with one as malformed and never acks it, so it would be resent for 24 h. Nothing else is filtered.
     * The arousal test's readings ([ImuReading], [ScalarReading], [PpgRawReading], [PpgReading]) are not batch samples:
     * they are ignored here, so the 60 s batches stay as they are.
     */
    fun add(reading: SensorReading) {
        when (reading) {
            is HrReading -> ibi += reading.toIbiSamples()
            is EdaReading -> if (reading.value.isFinite()) eda += reading.toEdaSample()
            is AccelReading -> if (reading.isFinite()) accel += reading
            is ImuReading, is ScalarReading, is PpgRawReading, is PpgReading -> Unit
        }
    }

    /** Everything collected so far (motion reduced per second), leaving the buffer empty. */
    fun drain(): WindowSamples {
        val samples = WindowSamples(ibi.toList(), eda.toList(), MotionReducer.reduce(accel))
        clear()
        return samples
    }

    /** Drops everything collected so far. */
    fun clear() {
        ibi.clear()
        eda.clear()
        accel.clear()
    }
}

/** The contents of one closed window, in arrival order (motion sorted by second). */
internal data class WindowSamples(
    val ibi: List<IbiSample>,
    val eda: List<EdaSample>,
    val motion: List<MotionSample>,
)

/**
 * Every interval of the data point gets the data point's timestamp, in list order, with its status passed through
 * (M9 brief §3). Nothing is filtered.
 */
internal fun HrReading.toIbiSamples(): List<IbiSample> =
    ibiMs.zip(ibiStatus) { ms, status -> IbiSample(ts = ts, ms = ms, status = status) }

private fun AccelReading.isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

/** Value and status passed through. */
internal fun EdaReading.toEdaSample(): EdaSample = EdaSample(ts = ts, value = value, status = status)
