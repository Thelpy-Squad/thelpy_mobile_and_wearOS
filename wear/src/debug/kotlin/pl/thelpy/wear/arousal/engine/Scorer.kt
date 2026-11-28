package pl.thelpy.wear.arousal.engine

import kotlin.math.tanh

/*
 * Arousal field test (debug builds only): the scored step of `uni-ml-project/replay/model_spec.py` (`logits`,
 * `_hr_excess_values`) and `replay/detectors.py` (`sigmoid`). HR in excess of motion, imputation, scaling and the
 * linear part. The sums are plain loops in feature order, the order the reference's results were verified against.
 */

/** The scored step: logit, probability (sigmoid), how many feature_order values were missing, the excess values. */
internal class Score(
    val logit: Double,
    val probability: Double,
    val imputed: Int,
    val excess: DoubleArray,
)

/** Scores one step from its unimputed inputs. NaN means missing, as in the reference. */
internal object Scorer {
    private const val HALF: Double = 0.5

    /** Logistic function; NaN stays NaN. */
    fun sigmoid(x: Double): Double = HALF * (1.0 + tanh(HALF * x))

    /**
     * [inputs] must hold every name of `spec.inputFeatures` (NaN = missing), else IllegalArgumentException naming the
     * missing ones. Excess values come from the unimputed inputs; `imputed` counts the NaN among inputs and excess.
     */
    fun score(
        spec: ModelSpec,
        inputs: Map<String, Double>,
    ): Score {
        val missing = spec.inputFeatures.filterNot { it in inputs }
        require(missing.isEmpty()) { "feature table lacks input(s): ${missing.joinToString()}" }
        val raw = DoubleArray(spec.inputFeatures.size) { inputs.getValue(spec.inputFeatures[it]) }
        val excess = spec.hrExcess?.let { hrExcess(it, inputs) } ?: DoubleArray(0)
        val values = raw + excess
        var imputed = 0
        var sum = 0.0
        for (i in values.indices) {
            val isMissing = values[i].isNaN()
            if (isMissing) imputed++
            val x = if (isMissing) spec.imputeMedian[i] else values[i]
            sum += spec.coef[i] * ((x - spec.scalerMean[i]) / spec.scalerScale[i])
        }
        val logit = spec.intercept + sum
        return Score(logit = logit, probability = sigmoid(logit), imputed = imputed, excess = excess)
    }

    /** Per heart-rate column: h minus its motion-explained part; a missing motion input takes its motion_impute. */
    private fun hrExcess(
        step: HrExcess,
        inputs: Map<String, Double>,
    ): DoubleArray =
        DoubleArray(step.hrCols.size) { k ->
            val hr = step.hrCols[k]
            val slope = step.coef.getValue(hr)
            var motion = 0.0
            for (column in step.motionCols) {
                val value = inputs.getValue(column)
                val filled = if (value.isNaN()) step.motionImpute.getValue(column) else value
                motion += slope.getValue(column) * filled
            }
            inputs.getValue(hr) - (step.intercept.getValue(hr) + motion)
        }
}
