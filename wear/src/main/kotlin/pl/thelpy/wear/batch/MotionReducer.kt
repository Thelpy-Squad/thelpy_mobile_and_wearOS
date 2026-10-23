package pl.thelpy.wear.batch

import pl.thelpy.core.model.MotionSample
import pl.thelpy.wear.sensing.AccelReading
import java.time.temporal.ChronoUnit
import kotlin.math.sqrt

/**
 * Accelerometer (about 25 Hz) → one [MotionSample] per second (M9 brief §3): the population variance of the
 * acceleration magnitude `sqrt(x² + y² + z²)` of the samples whose timestamp falls in that second, stamped with the
 * start of the second. Seconds without samples produce nothing. Computed in `Double`, sent as `Float`.
 */
internal object MotionReducer {
    fun reduce(samples: List<AccelReading>): List<MotionSample> =
        samples
            .groupBy { it.ts.truncatedTo(ChronoUnit.SECONDS) }
            .toSortedMap()
            .map { (second, inSecond) ->
                MotionSample(ts = second, variance = populationVariance(inSecond.map(::magnitude)).toFloat())
            }

    fun magnitude(sample: AccelReading): Double {
        val x = sample.x.toDouble()
        val y = sample.y.toDouble()
        val z = sample.z.toDouble()
        return sqrt(x * x + y * y + z * z)
    }

    /** Σ(v − mean)² / n; 0 for a single value. */
    fun populationVariance(values: List<Double>): Double {
        require(values.isNotEmpty()) { "variance of no values" }
        val mean = values.average()
        return values.sumOf { (it - mean) * (it - mean) } / values.size
    }
}
