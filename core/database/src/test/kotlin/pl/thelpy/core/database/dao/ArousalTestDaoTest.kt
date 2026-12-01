package pl.thelpy.core.database.dao

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.database.DatabaseTest
import pl.thelpy.core.database.model.ModelVerdictEntity
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant

/** The arousal test's DAOs for the watch model: MODEL survey rows and the verdict table (in-memory database). */
class ArousalTestDaoTest : DatabaseTest() {
    private fun verdict(
        seconds: Long,
        probability: Double? = 0.4,
        onWrist: Boolean = true,
        hrBpm: Double? = null,
    ) = ModelVerdictEntity(
        t = t0Plus(seconds),
        probability = probability,
        fired = false,
        worn = probability != null,
        onWrist = onWrist,
        imputed = 0,
        motion = null,
        modelId = "app_field",
        modelVersion = "step7-2026-11-25",
        computeMs = 12,
        receivedAt = t0Plus(seconds + 5),
        hrBpm = hrBpm,
    )

    private fun survey(
        id: String,
        trigger: SurveyTrigger,
        scheduledAt: Instant?,
        promptedAt: Instant?,
    ) = SurveyResponseEntity(
        id = id,
        trigger = trigger,
        momentId = null,
        scheduledAt = scheduledAt,
        promptedAt = promptedAt,
        answeredAt = null,
        updatedAt = null,
        arousal = null,
        valence = null,
    )

    @Test
    fun modelRow_roundTripsWithItsTrigger() =
        runTest {
            val row = survey("model-${t0Plus(30).toEpochMilli()}", SurveyTrigger.MODEL, t0Plus(30), t0Plus(31))

            assertTrue(db.surveyResponseDao().insertIfAbsent(row) != -1L)
            assertEquals(row, db.surveyResponseDao().get(row.id))
            assertEquals(SurveyTrigger.MODEL, db.surveyResponseDao().get(row.id)?.trigger)
        }

    @Test
    fun countPrompted_countsPromptedRowsOfOneTriggerByScheduledTime() =
        runTest {
            val surveys = db.surveyResponseDao()
            surveys.insertIfAbsent(survey("model-a", SurveyTrigger.MODEL, t0Plus(0), t0Plus(1)))
            surveys.insertIfAbsent(survey("model-b", SurveyTrigger.MODEL, t0Plus(60), t0Plus(61)))
            // `until` is exclusive.
            surveys.insertIfAbsent(survey("model-c", SurveyTrigger.MODEL, t0Plus(120), t0Plus(121)))
            // Not prompted, and another trigger.
            surveys.insertIfAbsent(survey("model-d", SurveyTrigger.MODEL, t0Plus(30), null))
            surveys.insertIfAbsent(survey("random-1", SurveyTrigger.RANDOM, t0Plus(30), t0Plus(30)))

            assertEquals(2, surveys.countPrompted(SurveyTrigger.MODEL, T0, t0Plus(120)))
        }

    @Test
    fun latestPromptedAt_isTheNewestPromptOfAnyTrigger_andNullWithoutPrompts() =
        runTest {
            val surveys = db.surveyResponseDao()
            assertNull(surveys.latestPromptedAt())

            surveys.insertIfAbsent(survey("random-1", SurveyTrigger.RANDOM, t0Plus(10), t0Plus(10)))
            surveys.insertIfAbsent(survey("model-2", SurveyTrigger.MODEL, t0Plus(50), t0Plus(51)))
            surveys.insertIfAbsent(survey("moment-3", SurveyTrigger.MANUAL, t0Plus(90), null))

            assertEquals(t0Plus(51), surveys.latestPromptedAt())
        }

    @Test
    fun verdicts_keepTheFirstValuesOfAWindow_andReadInTimeOrder() =
        runTest {
            val dao = db.modelVerdictDao()
            assertEquals(listOf(true, true), dao.insertAll(listOf(verdict(60), verdict(30))).map { it != -1L })

            // A resent window with other values is ignored and reported as -1.
            assertEquals(listOf(-1L), dao.insertAll(listOf(verdict(60, probability = 0.9))))
            assertEquals(listOf(verdict(30), verdict(60)), dao.between(T0, t0Plus(120)))
        }

    @Test
    fun verdicts_keepOnWristTrueAndFalse() =
        runTest {
            val dao = db.modelVerdictDao()
            dao.insertAll(listOf(verdict(0, onWrist = true), verdict(30, onWrist = false)))

            assertEquals(listOf(true, false), dao.between(T0, t0Plus(60)).map { it.onWrist })
            assertEquals(verdict(30, onWrist = false), dao.latest())
        }

    @Test
    fun verdicts_keepTheHeartRateOfAWindow_andANullStaysNull() =
        runTest {
            val dao = db.modelVerdictDao()
            dao.insertAll(listOf(verdict(0, hrBpm = 72.4), verdict(30)))

            assertEquals(listOf(72.4, null), dao.between(T0, t0Plus(60)).map { it.hrBpm })
        }

    @Test
    fun verdicts_betweenIsFromInclusiveAndUntilExclusive_andObserveFromFollowsTheSameOrder() =
        runTest {
            val dao = db.modelVerdictDao()
            dao.insertAll(listOf(verdict(0), verdict(30), verdict(60)))

            assertEquals(listOf(verdict(0), verdict(30)), dao.between(T0, t0Plus(60)))
            assertEquals(listOf(verdict(30), verdict(60)), dao.observeFrom(t0Plus(30)).first())
        }

    @Test
    fun verdicts_latestIsTheNewestWindow_andNullWhenEmpty() =
        runTest {
            val dao = db.modelVerdictDao()
            assertNull(dao.latest())
            assertNull(dao.observeLatest().first())

            dao.insertAll(listOf(verdict(60), verdict(0), verdict(30)))

            assertEquals(verdict(60), dao.latest())
            assertEquals(verdict(60), dao.observeLatest().first())
        }

    @Test
    fun verdicts_deleteBeforeRemovesOlderWindowsAndCountsThem() =
        runTest {
            val dao = db.modelVerdictDao()
            dao.insertAll(listOf(verdict(0), verdict(30), verdict(60)))

            assertEquals(1, dao.deleteBefore(t0Plus(30)))
            assertEquals(listOf(verdict(30), verdict(60)), dao.between(T0, t0Plus(120)))
        }
}
