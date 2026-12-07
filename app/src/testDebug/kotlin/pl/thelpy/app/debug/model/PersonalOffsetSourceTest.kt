package pl.thelpy.app.debug.model

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.model.PersonalStatus.Collecting
import pl.thelpy.app.debug.model.PersonalStatus.Fitted
import pl.thelpy.app.debug.model.PersonalStatus.Pending
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant

/**
 * The per-person offset's status (debug only): it waits for the first 20 labelled surveys, fits them once the fit has
 * settled for an hour, and keeps the stored fit while the verdicts age out. Only deleting the surveys clears it. Survey
 * k is a RANDOM prompt at START + k h, answered two minutes later, with one verdict at the prompt.
 */
class PersonalOffsetSourceTest {
    private val repository = FakeArousalTestRepository()
    private val switches = InMemoryModelSettingsStore()
    private val clock = TestClock(START)
    private val source = PersonalOffsetSource(repository, switches, clock)

    @Test
    fun belowTwentyLabelledSurveysTheStatusIsCollecting() =
        runTest {
            labelSurveys(count = 19)

            assertEquals(Collecting(19), source.status())
            assertEquals(null, switches.personalFit.first())
        }

    @Test
    fun twentyLabelledSurveysArePendingUntilAnHourAfterTheFitTime() =
        runTest {
            labelSurveys(count = 20)
            clock.setTo(FIT_TIME.plus(Duration.ofMinutes(59)))

            assertEquals(Pending(20, FIT_TIME.plus(SETTLE)), source.status())
            assertEquals(null, switches.personalFit.first())
        }

    @Test
    fun theFitIsStoredOnceItHasSettled() =
        runTest {
            labelSurveys(count = 20)
            clock.setTo(FIT_TIME.plus(SETTLE))

            val fitted = source.status() as Fitted
            assertEquals(20, fitted.labelled)
            assertEquals(20, fitted.used)
            assertEquals(FIT_TIME, fitted.fitTime)
            // Every survey is labelled high and every verdict is p = 0.3, so the offset is positive.
            assertTrue(fitted.offset > 0.0)
            val x = DoubleArray(20) { PersonalOffset.logit(LOW_P) }
            assertEquals(PersonalOffset.fitOffset(x, DoubleArray(20) { 1.0 }), fitted.offset, TOLERANCE)
            assertEquals(StoredPersonalFit(fitted.offset, FIT_TIME.toEpochMilli(), 20), switches.personalFit.first())
        }

    @Test
    fun theFitIsFrozenWhenTheVerdictsAgeOut() =
        runTest {
            labelSurveys(count = 20)
            clock.setTo(FIT_TIME.plus(SETTLE))
            val fitted = source.status()

            // The 30-day retention deletes the verdicts; the surveys stay.
            repository.verdicts.value = emptyMap()

            assertEquals(fitted, source.status())
        }

    @Test
    fun theStoredFitIsClearedWhenTheSurveysAreErased() =
        runTest {
            labelSurveys(count = 20)
            clock.setTo(FIT_TIME.plus(SETTLE))
            source.status()

            // Delete-all erases the surveys: the fit they gave goes with them.
            repository.responses.value = emptyMap()

            assertEquals(Collecting(0), source.status())
            assertEquals(null, switches.personalFit.first())
        }

    @Test
    fun offWristVerdictsAndVerdictsWithoutAProbabilityAreIgnoredByTheFit() =
        runTest {
            labelSurveys(count = 20)
            clock.setTo(FIT_TIME.plus(SETTLE))
            val clean = source.status()

            // Junk in every hit window: off the wrist with a high p, and on the wrist with no p. Counted, either would
            // raise the highest logit of its survey and so the offset.
            switches.savePersonalFit(null)
            val junk =
                (0 until 20).flatMap { index ->
                    val refAt = refAt(index)
                    listOf(
                        modelVerdict(refAt.minusSeconds(120), onWrist = false).copy(probability = JUNK_P),
                        modelVerdict(refAt.minusSeconds(60), worn = false),
                    )
                }
            repository.verdicts.value = repository.verdicts.value + junk.associateBy { it.t }

            assertEquals(clean, source.status())
        }

    @Test
    fun modelSurveysDoNotCountAsLabelled() =
        runTest {
            labelSurveys(count = 19)
            repeat(5) { index ->
                val at = START.plus(Duration.ofHours(30L + index))
                val model = modelSurvey(at)
                repository.responses.value = repository.responses.value + (model.id to model)
            }

            assertEquals(Collecting(19), source.status())
        }

    /** Adds [count] labelled RANDOM surveys, each with one on-wrist verdict at its prompt, p = 0.3. */
    private fun labelSurveys(count: Int) {
        repeat(count) { index ->
            val refAt = refAt(index)
            val survey = answeredRandomSurvey(index, refAt, arousal = HIGH_AROUSAL)
            repository.responses.value = repository.responses.value + (survey.id to survey)
            repository.verdicts.value =
                repository.verdicts.value + (refAt to modelVerdict(refAt).copy(probability = LOW_P))
        }
    }

    private fun refAt(index: Int): Instant = START.plus(Duration.ofHours(index.toLong()))

    private fun modelSurvey(at: Instant): SurveyResponse =
        SurveyResponse(
            id = "model-${at.toEpochMilli()}",
            trigger = SurveyTrigger.MODEL,
            momentId = null,
            scheduledAt = at,
            promptedAt = at,
            answeredAt = at.plusSeconds(ANSWER_SECONDS),
            updatedAt = at.plusSeconds(ANSWER_SECONDS),
            arousal = HIGH_AROUSAL,
            valence = 50,
        )

    private companion object {
        val START: Instant = warsaw(2026, 11, 10, 8, 0)

        /** The 20th survey (index 19) is answered two minutes after its prompt; its hit window ends 3 min after it. */
        val FIT_TIME: Instant = START.plus(Duration.ofHours(19)).plusSeconds(180)
        val SETTLE: Duration = Duration.ofHours(1)
        const val HIGH_AROUSAL = 70
        const val LOW_P = 0.3
        const val JUNK_P = 0.99
        const val ANSWER_SECONDS = 120L
        const val TOLERANCE = 1e-9
    }
}
