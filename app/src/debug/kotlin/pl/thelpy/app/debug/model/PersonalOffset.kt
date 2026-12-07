package pl.thelpy.app.debug.model

import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.tanh

// Per-person offset of the arousal model (arousal test, debug only): a port of replay/personal.py
// (PersonalizedDetector, _labelled_surveys, _fit_offset) with the defaults of replay/config.py (PersonalCfg,
// ScoringCfg). Pure functions: the survey rows and the verdicts go in, nothing here reads a file or the clock. The
// Python code is the reference; PersonalOffsetGoldenTest keeps the two equal, so change them together.

/** One survey as the fit sees it: its trigger, the moment it refers to, its answer time and its arousal (0..100). */
internal data class PersonalSurvey(
    val trigger: SurveyTrigger,
    val refAtMs: Long?,
    val answeredAtMs: Long?,
    val arousal: Int?,
)

/** One verdict's logit at its time (epoch ms). */
internal data class LogitStep(
    val tMs: Long,
    val logit: Double,
)

/** The fit: the labelled surveys, the surveys read (with a finite logit in their window), the offset, the fit time. */
internal data class PersonalFit(
    val labelled: Int,
    val used: Int,
    val offset: Double,
    val fitTimeMs: Long?,
)

internal object PersonalOffset {
    const val N_SURVEYS = 20 // PersonalCfg.n_surveys
    const val OFFSET_L2 = 1.0 // PersonalCfg.offset_l2
    const val HIT_BEFORE_MS = 600_000L // ScoringCfg.hit_before_min = 10
    const val HIT_AFTER_MS = 180_000L // ScoringCfg.hit_after_min = 3
    const val NEWTON_STEPS = 50 // _NEWTON_STEPS
    const val NEWTON_TOLERANCE = 1e-9 // the Newton step below which the fit has converged

    /**
     * PersonalCfg.triggers. MODEL is not here: the replay maps the model's surveys to OTHER, which is not here either.
     */
    val TRIGGERS: Set<SurveyTrigger> = setOf(SurveyTrigger.RANDOM, SurveyTrigger.ALERT, SurveyTrigger.MANUAL)

    private const val NEUTRAL_AROUSAL = 50
    private const val HALF = 0.5

    /**
     * A survey as the replay's loader reads it (`_zip_surveys`): ALERT and MANUAL refer to the moment's start, RANDOM
     * to the prompt (the planned time without one), MODEL the same as RANDOM.
     */
    fun survey(response: SurveyResponse): PersonalSurvey {
        val refAt =
            when (response.trigger) {
                SurveyTrigger.ALERT, SurveyTrigger.MANUAL -> response.scheduledAt
                SurveyTrigger.RANDOM, SurveyTrigger.MODEL -> response.promptedAt ?: response.scheduledAt
            }
        return PersonalSurvey(
            trigger = response.trigger,
            refAtMs = refAt?.toEpochMilli(),
            answeredAtMs = response.answeredAt?.toEpochMilli(),
            arousal = response.arousal,
        )
    }

    /**
     * `_labelled_surveys`: answered, arousal other than the neutral 50, a trigger of [TRIGGERS]. The order is the
     * loader's (a stable sort by ref_at) and then the answer order (a stable sort by answered_at).
     */
    fun labelled(surveys: List<PersonalSurvey>): List<PersonalSurvey> =
        surveys
            .filter { survey ->
                survey.refAtMs != null &&
                    survey.answeredAtMs != null &&
                    survey.arousal != null &&
                    survey.arousal != NEUTRAL_AROUSAL &&
                    survey.trigger in TRIGGERS
            }.sortedBy { it.refAtMs }
            .sortedBy { it.answeredAtMs }

    /**
     * `PersonalizedDetector.run`: fitted once on the first [N_SURVEYS] labelled surveys. The fit time is the later of
     * the last used answer and the end of the last hit window it read. Not fitted when there are fewer labels. The
     * [steps] are the verdicts with a probability; each one's logit is read once per survey window.
     */
    fun fit(
        surveys: List<PersonalSurvey>,
        steps: List<LogitStep>,
    ): PersonalFit {
        val labelled = labelled(surveys)
        if (labelled.size < N_SURVEYS) return PersonalFit(labelled.size, used = 0, offset = 0.0, fitTimeMs = null)
        val used = labelled.take(N_SURVEYS)
        val answersMs = used.mapNotNull { it.answeredAtMs }
        val refsMs = used.mapNotNull { it.refAtMs }
        val fitTimeMs = max(answersMs.last(), refsMs.max() + HIT_AFTER_MS)
        val (x, y) = windowLogits(used, steps)
        return PersonalFit(
            labelled = labelled.size,
            used = x.size,
            offset = fitOffset(x, y, OFFSET_L2),
            fitTimeMs = fitTimeMs,
        )
    }

    // Detekt: two stop rules of the Newton loop (as _fit_offset has them) and its index, which is only a count.

    /**
     * `_fit_offset`: the argmin of the logistic loss of sigmoid(x + b) plus l2 * b^2, by Newton steps from b = 0. Zero
     * with no points.
     */
    @Suppress("LoopWithTooManyJumpStatements", "UnusedPrivateProperty")
    fun fitOffset(
        x: DoubleArray,
        y: DoubleArray,
        l2: Double = OFFSET_L2,
    ): Double {
        if (x.isEmpty()) return 0.0
        var b = 0.0
        for (iteration in 0 until NEWTON_STEPS) {
            var residualSum = 0.0
            var curvatureSum = 0.0
            for (index in x.indices) {
                val p = sigmoid(x[index] + b)
                residualSum += p - y[index]
                curvatureSum += p * (1.0 - p)
            }
            val gradient = residualSum + 2.0 * l2 * b
            val curvature = curvatureSum + 2.0 * l2
            if (curvature <= 0.0) break
            val step = gradient / curvature
            b -= step
            if (abs(step) < NEWTON_TOLERANCE) break
        }
        return b
    }

    /** The logistic function as `replay/detectors.py` writes it: 0.5 * (1 + tanh(x / 2)). */
    fun sigmoid(x: Double): Double = HALF * (1.0 + tanh(HALF * x))

    /** The logit of a probability, ln(p) - ln1p(-p); p = 0 gives -inf and p = 1 gives +inf. */
    fun logit(p: Double): Double = ln(p) - ln1p(-p)

    /**
     * The fired flags after the fit time: a step after [PersonalFit.fitTimeMs] fires when the shifted logit reaches
     * [threshold]; a step without a probability never fires. Steps up to the fit time keep the watch's flag, and every
     * step does when the fit is not fitted.
     */
    fun personalise(
        steps: List<FilterStep>,
        fit: PersonalFit,
        threshold: Double,
    ): List<FilterStep> {
        val fitTimeMs = fit.fitTimeMs ?: return steps
        return steps.map { step ->
            if (step.tMs <= fitTimeMs) {
                step
            } else {
                val probability = step.probability
                step.copy(fired = probability != null && sigmoid(logit(probability) + fit.offset) >= threshold)
            }
        }
    }

    // Detekt flags the lines after `?: continue` as unreachable; the compiler finds them reachable.

    /**
     * Per survey read: the highest finite logit of the steps in [ref - HIT_BEFORE_MS, ref + HIT_AFTER_MS] (both ends
     * included) and its label (1.0 for arousal above 50). A survey with no finite logit in its window is skipped.
     */
    @Suppress("LoopWithTooManyJumpStatements", "UnreachableCode")
    private fun windowLogits(
        surveys: List<PersonalSurvey>,
        steps: List<LogitStep>,
    ): Pair<DoubleArray, DoubleArray> {
        val xs = mutableListOf<Double>()
        val ys = mutableListOf<Double>()
        for (survey in surveys) {
            val refAtMs = survey.refAtMs ?: continue
            val arousal = survey.arousal ?: continue
            val highest =
                steps
                    .filter { it.tMs in (refAtMs - HIT_BEFORE_MS)..(refAtMs + HIT_AFTER_MS) && it.logit.isFinite() }
                    .maxOfOrNull { it.logit } ?: continue
            xs.add(highest)
            ys.add(if (arousal > NEUTRAL_AROUSAL) 1.0 else 0.0)
        }
        return xs.toDoubleArray() to ys.toDoubleArray()
    }
}
