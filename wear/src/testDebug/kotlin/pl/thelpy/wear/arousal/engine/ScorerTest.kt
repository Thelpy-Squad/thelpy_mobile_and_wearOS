package pl.thelpy.wear.arousal.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.exp

/** The logistic step: sigmoid values, a hand-computed three-input model with an HR excess, and the shipped asset. */
internal class ScorerTest {
    @Test
    fun sigmoidIsHalfAtZeroAndSaturatesAtTheTails() {
        assertEquals(0.5, Scorer.sigmoid(0.0), 0.0)
        assertEquals(1.0 / (1.0 + exp(-2.0)), Scorer.sigmoid(2.0), 1e-12)
        assertEquals(1.0, Scorer.sigmoid(800.0), 0.0)
        assertEquals(0.0, Scorer.sigmoid(-800.0), 0.0)
    }

    @Test
    fun tinyModelWithAMissingInputAndAFullExcess() {
        val score = Scorer.score(tinyModel(), mapOf("m" to 3.0, "h" to 80.0, "x" to Double.NaN))
        // excess = 80 - (10 + 2 * 3) = 64; x is imputed to 5 (z = 0); z = [1, 2, 0, 64]
        assertEquals(64.0, score.excess[0], 0.0)
        assertEquals(1, score.imputed)
        assertEquals(0.2 + 0.5 * 1.0 - 0.25 * 2.0 + 0.01 * 64.0, score.logit, 1e-12)
        assertEquals(Scorer.sigmoid(score.logit), score.probability, 0.0)
    }

    @Test
    fun missingMotionTakesItsMotionImpute() {
        val score = Scorer.score(tinyModel(), mapOf("m" to Double.NaN, "h" to 80.0, "x" to 2.0))
        // motion = 2 * 1 (impute) = 2; excess = 80 - 12 = 68; m imputed to 1 (z = 0); x z = -3
        assertEquals(68.0, score.excess[0], 0.0)
        assertEquals(1, score.imputed)
        assertEquals(0.2 - 0.25 * 2.0 + 0.1 * -3.0 + 0.01 * 68.0, score.logit, 1e-12)
    }

    @Test
    fun missingHeartRateLeavesItsExcessMissingAndImputed() {
        val score = Scorer.score(tinyModel(), mapOf("m" to 3.0, "h" to Double.NaN, "x" to 5.0))
        // h imputed to 60 (z = 0), excess NaN imputed to 0 (z = 0), x z = 0, m z = 1
        assertTrue(score.excess[0].isNaN())
        assertEquals(2, score.imputed)
        assertEquals(0.2 + 0.5, score.logit, 1e-12)
    }

    @Test
    fun assetWithEveryInputMissingScoresTheImputedMedians() {
        val spec = ModelSpec.parse(File(ASSET).readText())
        val score = Scorer.score(spec, spec.inputFeatures.associateWith { Double.NaN })
        var expected = spec.intercept
        for (i in spec.featureOrder.indices) {
            expected += spec.coef[i] * ((spec.imputeMedian[i] - spec.scalerMean[i]) / spec.scalerScale[i])
        }
        assertEquals(66, score.imputed)
        assertEquals(expected, score.logit, 1e-9)
        assertTrue(score.excess.all { it.isNaN() })
    }

    @Test
    fun missingInputKeyIsAnIllegalArgumentNamingTheKey() {
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                Scorer.score(tinyModel(), mapOf("m" to 3.0, "h" to 80.0))
            }
        assertTrue(error.message.orEmpty().contains("x"))
    }

    private fun tinyModel(): ModelSpec =
        ModelSpec(
            name = "tiny",
            version = null,
            inputFeatures = listOf("m", "h", "x"),
            featureOrder = listOf("m", "h", "x", "h_excess"),
            imputeMedian = doubleArrayOf(1.0, 60.0, 5.0, 0.0),
            scalerMean = doubleArrayOf(1.0, 60.0, 5.0, 0.0),
            scalerScale = doubleArrayOf(2.0, 10.0, 1.0, 1.0),
            coef = doubleArrayOf(0.5, -0.25, 0.1, 0.01),
            intercept = 0.2,
            threshold = 0.5,
            hrExcess =
                HrExcess(
                    hrCols = listOf("h"),
                    motionCols = listOf("m"),
                    motionImpute = mapOf("m" to 1.0),
                    intercept = mapOf("h" to 10.0),
                    coef = mapOf("h" to mapOf("m" to 2.0)),
                ),
            personBaseline = null,
        )

    private companion object {
        const val ASSET = "src/debug/assets/arousal/app_field.json"
    }
}
