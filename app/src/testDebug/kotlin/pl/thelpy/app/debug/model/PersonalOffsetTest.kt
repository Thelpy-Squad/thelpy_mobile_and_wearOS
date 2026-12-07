package pl.thelpy.app.debug.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.daychart.MODEL_THRESHOLD
import pl.thelpy.app.debug.model.PersonalOffset.HIT_AFTER_MS
import pl.thelpy.app.debug.model.PersonalOffset.HIT_BEFORE_MS
import pl.thelpy.app.debug.model.PersonalOffset.N_SURVEYS
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant
import kotlin.math.abs

private const val REF = 1_700_000_000_000L
private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 3_600_000L
private const val STEP_MS = 30_000L

// The fit and the personalisation of the per-person offset (arousal test, debug only). Each rule of
// app/src/debug/.../PersonalOffset.kt has a test; PersonalOffsetGoldenTest checks the port against the Python replay.
class PersonalOffsetTest {
    @Test
    fun alertAndManualReferToTheStartOfTheMoment() {
        val alert = PersonalOffset.survey(response(SurveyTrigger.ALERT, scheduledMs = 1_000, promptedMs = 2_000))
        val manual = PersonalOffset.survey(response(SurveyTrigger.MANUAL, scheduledMs = 1_000, promptedMs = 2_000))

        assertEquals(1_000L, alert.refAtMs)
        assertEquals(1_000L, manual.refAtMs)
    }

    @Test
    fun randomAndModelReferToThePromptOrElseThePlan() {
        val prompted = PersonalOffset.survey(response(SurveyTrigger.RANDOM, scheduledMs = 1_000, promptedMs = 2_000))
        val unprompted = PersonalOffset.survey(response(SurveyTrigger.RANDOM, scheduledMs = 1_000, promptedMs = null))
        val modelPrompted =
            PersonalOffset.survey(
                response(SurveyTrigger.MODEL, scheduledMs = 1_000, promptedMs = 2_000),
            )
        val modelUnprompted =
            PersonalOffset.survey(
                response(SurveyTrigger.MODEL, scheduledMs = 1_000, promptedMs = null),
            )

        assertEquals(2_000L, prompted.refAtMs)
        assertEquals(1_000L, unprompted.refAtMs)
        assertEquals(2_000L, modelPrompted.refAtMs)
        assertEquals(1_000L, modelUnprompted.refAtMs)
    }

    @Test
    fun surveyCarriesTheAnswerTimeAndTheArousal() {
        val answered =
            PersonalOffset.survey(
                response(SurveyTrigger.RANDOM, scheduledMs = 1_000, answeredMs = 3_000, arousal = 70),
            )
        val unanswered =
            PersonalOffset.survey(
                response(SurveyTrigger.RANDOM, scheduledMs = 1_000, answeredMs = null, arousal = null),
            )

        assertEquals(3_000L, answered.answeredAtMs)
        assertEquals(70, answered.arousal)
        assertNull(unanswered.answeredAtMs)
        assertNull(unanswered.arousal)
    }

    @Test
    fun onlyRandomAlertAndManualAreTheLabelledTriggers() {
        assertEquals(setOf(SurveyTrigger.RANDOM, SurveyTrigger.ALERT, SurveyTrigger.MANUAL), PersonalOffset.TRIGGERS)
    }

    @Test
    fun unansweredRowsAreNotLabelled() {
        assertEquals(emptyList<PersonalSurvey>(), PersonalOffset.labelled(listOf(labelledRow(answeredMs = null))))
    }

    @Test
    fun rowsWithoutArousalAreNotLabelled() {
        assertEquals(emptyList<PersonalSurvey>(), PersonalOffset.labelled(listOf(labelledRow(arousal = null))))
    }

    @Test
    fun rowsWithoutReferenceTimeAreNotLabelled() {
        assertEquals(emptyList<PersonalSurvey>(), PersonalOffset.labelled(listOf(labelledRow(refMs = null))))
    }

    @Test
    fun neutralArousalOfFiftyIsNotLabelled() {
        assertEquals(emptyList<PersonalSurvey>(), PersonalOffset.labelled(listOf(labelledRow(arousal = 50))))
    }

    @Test
    fun arousalOfFortyNineAndFiftyOneAreLabelled() {
        assertEquals(2, PersonalOffset.labelled(listOf(labelledRow(arousal = 49), labelledRow(arousal = 51))).size)
    }

    @Test
    fun modelAndOtherSurveysAreNotLabelled() {
        val model = labelledRow(trigger = SurveyTrigger.MODEL)

        assertEquals(emptyList<PersonalSurvey>(), PersonalOffset.labelled(listOf(model)))
    }

    @Test
    fun labelledKeepsTheReferenceOrderAndThenTheAnswerOrder() {
        val late = labelledRow(refMs = 3_000, answeredMs = 9_000)
        val early = labelledRow(refMs = 1_000, answeredMs = 9_000)
        val middle = labelledRow(refMs = 2_000, answeredMs = 5_000)

        val ordered = PersonalOffset.labelled(listOf(late, early, middle))

        assertEquals(listOf(middle, early, late), ordered)
    }

    @Test
    fun fewerThanTwentyLabelledSurveysAreNotFitted() {
        val fit = PersonalOffset.fit(cohort(N_SURVEYS - 1), emptyList())

        assertEquals(PersonalFit(labelled = N_SURVEYS - 1, used = 0, offset = 0.0, fitTimeMs = null), fit)
    }

    @Test
    fun twentyLabelledSurveysAreFitted() {
        val fit = PersonalOffset.fit(cohort(N_SURVEYS), emptyList())

        assertEquals(N_SURVEYS, fit.labelled)
        assertNotNull(fit.fitTimeMs)
    }

    @Test
    fun fitUsesOnlyTheFirstTwentyLabelledSurveys() {
        val steps = (0..N_SURVEYS).map { index -> step(REF + index * HOUR_MS, logit = index * 0.1 - 1.0) }
        val twentyOne = PersonalOffset.fit(cohort(N_SURVEYS + 1), steps + step(REF + N_SURVEYS * HOUR_MS, logit = 10.0))
        val twenty = PersonalOffset.fit(cohort(N_SURVEYS), steps)

        assertEquals(N_SURVEYS + 1, twentyOne.labelled)
        assertEquals(N_SURVEYS, twentyOne.used)
        assertEquals(twenty.offset, twentyOne.offset, 1e-12)
        assertEquals(twenty.fitTimeMs, twentyOne.fitTimeMs)
    }

    @Test
    fun fitTimeIsTheLaterOfTheLastAnswerAndTheLastReadWindowEnd() {
        val answeredEarly = PersonalOffset.fit(cohort(N_SURVEYS, answerAfterMs = MINUTE_MS), emptyList())
        val answeredLate = PersonalOffset.fit(cohort(N_SURVEYS, answerAfterMs = 20 * MINUTE_MS), emptyList())
        val lastRef = REF + (N_SURVEYS - 1) * HOUR_MS

        assertEquals(lastRef + HIT_AFTER_MS, answeredEarly.fitTimeMs)
        assertEquals(lastRef + 20 * MINUTE_MS, answeredLate.fitTimeMs)
    }

    @Test
    fun stepsAtTheWindowEdgesAreRead() {
        val atStart = PersonalOffset.fit(cohort(N_SURVEYS), listOf(step(REF - HIT_BEFORE_MS, logit = 2.0)))
        val atEnd = PersonalOffset.fit(cohort(N_SURVEYS), listOf(step(REF + HIT_AFTER_MS, logit = 2.0)))

        assertEquals(1, atStart.used)
        assertEquals(1, atEnd.used)
        assertEquals(PersonalOffset.fitOffset(doubleArrayOf(2.0), doubleArrayOf(1.0)), atStart.offset, 1e-12)
    }

    @Test
    fun stepsOutsideTheWindowEdgesAreNotRead() {
        val beforeStart = PersonalOffset.fit(cohort(N_SURVEYS), listOf(step(REF - HIT_BEFORE_MS - STEP_MS, 2.0)))
        val afterEnd = PersonalOffset.fit(cohort(N_SURVEYS), listOf(step(REF + HIT_AFTER_MS + STEP_MS, 2.0)))

        assertEquals(0, beforeStart.used)
        assertEquals(0, afterEnd.used)
        assertEquals(0.0, beforeStart.offset, 0.0)
    }

    @Test
    fun surveyWithoutAFiniteLogitInItsWindowIsSkipped() {
        val steps =
            listOf(step(REF, logit = Double.POSITIVE_INFINITY), step(REF + HOUR_MS, logit = Double.NEGATIVE_INFINITY)) +
                (3 until N_SURVEYS).map { index -> step(REF + index * HOUR_MS, logit = 0.0) }

        val fit = PersonalOffset.fit(cohort(N_SURVEYS), steps)

        assertEquals(N_SURVEYS - 3, fit.used)
    }

    @Test
    fun fitWithNoReadWindowHasZeroOffsetAndAFitTime() {
        val fit = PersonalOffset.fit(cohort(N_SURVEYS), emptyList())

        assertEquals(0, fit.used)
        assertEquals(0.0, fit.offset, 0.0)
        assertNotNull(fit.fitTimeMs)
    }

    @Test
    fun fitOffsetOfNoPointsIsZero() {
        assertEquals(0.0, PersonalOffset.fitOffset(DoubleArray(0), DoubleArray(0)), 0.0)
    }

    @Test
    fun balancedLabelsOnZeroLogitsGiveZeroOffset() {
        val offset = PersonalOffset.fitOffset(doubleArrayOf(0.0, 0.0, 0.0, 0.0), doubleArrayOf(1.0, 0.0, 1.0, 0.0))

        assertEquals(0.0, offset, 1e-9)
    }

    @Test
    fun highLabelsGivePositiveOffsetAndLowLabelsNegative() {
        val x = doubleArrayOf(-0.5, 0.2, -1.0)

        assertTrue(PersonalOffset.fitOffset(x, doubleArrayOf(1.0, 1.0, 1.0)) > 0.0)
        assertTrue(PersonalOffset.fitOffset(x, doubleArrayOf(0.0, 0.0, 0.0)) < 0.0)
    }

    @Test
    fun fitOffsetIsAStationaryPointOfTheRegularisedLoss() {
        val x = doubleArrayOf(0.3, -1.2, 2.0, 0.5, -0.4)
        val y = doubleArrayOf(1.0, 0.0, 1.0, 1.0, 0.0)

        val b = PersonalOffset.fitOffset(x, y, l2 = 1.0)
        val gradient = x.indices.sumOf { PersonalOffset.sigmoid(x[it] + b) - y[it] } + 2.0 * b

        assertEquals(0.0, gradient, 1e-6)
    }

    @Test
    fun strongerL2ShrinksTheOffsetTowardZero() {
        val x = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0)
        val y = doubleArrayOf(1.0, 1.0, 1.0, 1.0, 1.0)

        val weak = PersonalOffset.fitOffset(x, y, l2 = 0.1)
        val standard = PersonalOffset.fitOffset(x, y, l2 = 1.0)
        val strong = PersonalOffset.fitOffset(x, y, l2 = 10.0)

        assertTrue(weak > standard)
        assertTrue(standard > strong)
        assertTrue(abs(strong) < 1.0)
    }

    @Test
    fun logitOfHalfIsZeroAndOfZeroAndOneIsInfinite() {
        assertEquals(0.0, PersonalOffset.logit(0.5), 1e-12)
        assertEquals(Double.NEGATIVE_INFINITY, PersonalOffset.logit(0.0), 0.0)
        assertEquals(Double.POSITIVE_INFINITY, PersonalOffset.logit(1.0), 0.0)
    }

    @Test
    fun sigmoidInvertsTheLogit() {
        assertEquals(0.5, PersonalOffset.sigmoid(0.0), 1e-12)
        assertEquals(0.3, PersonalOffset.sigmoid(PersonalOffset.logit(0.3)), 1e-12)
        assertEquals(1.0, PersonalOffset.sigmoid(Double.POSITIVE_INFINITY), 0.0)
        assertEquals(0.0, PersonalOffset.sigmoid(Double.NEGATIVE_INFINITY), 0.0)
    }

    @Test
    fun stepsUpToTheFitTimeKeepTheWatchFlag() {
        val fit = PersonalFit(labelled = N_SURVEYS, used = N_SURVEYS, offset = 5.0, fitTimeMs = 1_000)
        val steps =
            listOf(
                filterStep(990, fired = false, probability = 0.9),
                filterStep(1_000, fired = false, probability = 0.9),
                filterStep(1_030, fired = false, probability = 0.2),
            )

        val fired = PersonalOffset.personalise(steps, fit, MODEL_THRESHOLD).map { it.fired }

        assertEquals(listOf(false, false, true), fired)
    }

    @Test
    fun stepsAfterTheFitTimeUseTheShiftedLogit() {
        val up = PersonalFit(labelled = N_SURVEYS, used = N_SURVEYS, offset = 1.0, fitTimeMs = 1_000)
        val down = PersonalFit(labelled = N_SURVEYS, used = N_SURVEYS, offset = -2.0, fitTimeMs = 1_000)
        val step = filterStep(1_030, fired = true, probability = 0.5)

        assertEquals(true, PersonalOffset.personalise(listOf(step), up, MODEL_THRESHOLD).single().fired)
        assertEquals(false, PersonalOffset.personalise(listOf(step), down, MODEL_THRESHOLD).single().fired)
    }

    @Test
    fun probabilityOneFiresAndProbabilityZeroDoesNotAfterTheFit() {
        val fit = PersonalFit(labelled = N_SURVEYS, used = N_SURVEYS, offset = 0.0, fitTimeMs = 1_000)
        val steps =
            listOf(
                filterStep(2_000, fired = false, probability = 1.0),
                filterStep(3_000, fired = true, probability = 0.0),
            )

        val fired = PersonalOffset.personalise(steps, fit, MODEL_THRESHOLD).map { it.fired }

        assertEquals(listOf(true, false), fired)
    }

    @Test
    fun stepWithoutProbabilityNeverFiresAfterTheFit() {
        val fit = PersonalFit(labelled = N_SURVEYS, used = N_SURVEYS, offset = 5.0, fitTimeMs = 1_000)
        val step = filterStep(2_000, fired = true, probability = null)

        assertEquals(false, PersonalOffset.personalise(listOf(step), fit, MODEL_THRESHOLD).single().fired)
    }

    @Test
    fun notFittedLeavesEveryStepUnchanged() {
        val fit = PersonalFit(labelled = N_SURVEYS - 1, used = 0, offset = 0.0, fitTimeMs = null)
        val steps =
            listOf(
                filterStep(1_000, fired = true, probability = 0.1),
                filterStep(2_000, fired = false, probability = 0.9),
            )

        assertEquals(steps, PersonalOffset.personalise(steps, fit, MODEL_THRESHOLD))
    }

    private fun response(
        trigger: SurveyTrigger,
        scheduledMs: Long? = REF,
        promptedMs: Long? = null,
        answeredMs: Long? = REF + MINUTE_MS,
        arousal: Int? = 80,
    ): SurveyResponse =
        SurveyResponse(
            id = "test-${trigger.name}",
            trigger = trigger,
            momentId = null,
            scheduledAt = scheduledMs?.let { Instant.ofEpochMilli(it) },
            promptedAt = promptedMs?.let { Instant.ofEpochMilli(it) },
            answeredAt = answeredMs?.let { Instant.ofEpochMilli(it) },
            updatedAt = null,
            arousal = arousal,
            valence = null,
        )

    private fun labelledRow(
        trigger: SurveyTrigger = SurveyTrigger.RANDOM,
        refMs: Long? = REF,
        answeredMs: Long? = REF + MINUTE_MS,
        arousal: Int? = 80,
    ): PersonalSurvey = PersonalSurvey(trigger, refMs, answeredMs, arousal)

    /** [count] labelled surveys one hour apart, answered [answerAfterMs] after the reference, all with high arousal. */
    private fun cohort(
        count: Int,
        answerAfterMs: Long = MINUTE_MS,
    ): List<PersonalSurvey> =
        (0 until count).map { index ->
            val refMs = REF + index * HOUR_MS
            labelledRow(refMs = refMs, answeredMs = refMs + answerAfterMs, arousal = 80)
        }

    private fun step(
        tMs: Long,
        logit: Double,
    ): LogitStep = LogitStep(tMs, logit)

    private fun filterStep(
        tMs: Long,
        fired: Boolean,
        probability: Double?,
    ): FilterStep =
        FilterStep(
            tMs = tMs,
            fired = fired,
            worn = probability != null,
            probability = probability,
            motion = null,
        )
}
