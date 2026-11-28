package pl.thelpy.app.debug.model

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.app.debug.model.ModelPromptOutcome.ALREADY_PROMPTED
import pl.thelpy.app.debug.model.ModelPromptOutcome.COOLDOWN
import pl.thelpy.app.debug.model.ModelPromptOutcome.DAILY_LIMIT
import pl.thelpy.app.debug.model.ModelPromptOutcome.NOTIFICATIONS_OFF
import pl.thelpy.app.debug.model.ModelPromptOutcome.NOT_AN_ALERT
import pl.thelpy.app.debug.model.ModelPromptOutcome.NO_VERDICT
import pl.thelpy.app.debug.model.ModelPromptOutcome.OFF
import pl.thelpy.app.debug.model.ModelPromptOutcome.OFF_WRIST
import pl.thelpy.app.debug.model.ModelPromptOutcome.PROMPTED
import pl.thelpy.app.debug.model.ModelPromptOutcome.QUIET_HOURS
import pl.thelpy.app.debug.model.ModelPromptOutcome.STALE
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant

/**
 * The MODEL prompt decision (spec §5.5): one test per outcome, in the order of the checks, plus the filters, quiet hours,
 * the daily limit (Warsaw day, DST), the cooldown and the single notification per verdict. Times are Warsaw wall clock
 * in November (CET) unless a test says otherwise.
 */
@Suppress("LargeClass") // One test per outcome and per rule of the decision.
class ModelPromptEvaluatorTest {
    private val end = warsaw(2026, 11, 10, 12, 0)
    private val repository = FakeArousalTestRepository()
    private val switches = InMemoryModelSettingsStore()
    private val settings =
        FakeSettingsRepository(AppSettings(consents = Consents(notifications = true, sensorData = true)))
    private val config = FakeConfigRepository()
    private val poster = RecordingSurveyPromptPoster()
    private val clock = TestClock(end.plusSeconds(ONE_MINUTE))

    private fun evaluator(): ModelPromptEvaluator =
        ModelPromptEvaluator(repository, switches, settings, config, poster, clock)

    /** Three fired steps; the last one is the first step the persistence filter keeps. */
    private suspend fun firedBurst(last: Instant = end) {
        repository.storeVerdicts(
            listOf(
                modelVerdict(last.minusSeconds(60), fired = true),
                modelVerdict(last.minusSeconds(30), fired = true),
                modelVerdict(last, fired = true),
            ),
        )
    }

    /** Forgets the stored verdicts and rows, then judges one fired step at [time] with the persistence filter off. */
    private suspend fun singleAlertAt(time: Instant): ModelPromptOutcome {
        repository.verdicts.value = emptyMap()
        repository.responses.value = emptyMap()
        repository.storeVerdicts(listOf(modelVerdict(time, fired = true)))
        clock.setTo(time.plusSeconds(ONE_MINUTE))
        return evaluator().evaluate()
    }

    @Test
    fun noVerdictGivesNoVerdict() =
        runTest {
            assertEquals(NO_VERDICT, evaluator().evaluate())
        }

    @Test
    fun switchOffGivesOffEvenForAnAlert() =
        runTest {
            firedBurst()
            switches.update { it.copy(notifications = false) }

            assertEquals(OFF, evaluator().evaluate())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aKeptAlertPromptsOnceWithTheVerdictRowId() =
        runTest {
            firedBurst()

            assertEquals(PROMPTED, evaluator().evaluate())
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
            assertEquals(listOf(end), repository.modelPrompts)
        }

    @Test
    fun verdictFourMinutesFiftyNineSecondsOldPrompts() =
        runTest {
            firedBurst()
            clock.setTo(end.plusSeconds(JUST_FRESH_SECONDS))

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun verdictFiveMinutesOneSecondOldIsStale() =
        runTest {
            firedBurst()
            clock.setTo(end.plusSeconds(JUST_FRESH_SECONDS + 2))

            assertEquals(STALE, evaluator().evaluate())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aWatchClockAheadOfThePhoneIsStaleToo() =
        runTest {
            firedBurst()
            clock.setTo(end.minusSeconds(JUST_FRESH_SECONDS + 2))

            assertEquals(STALE, evaluator().evaluate())
        }

    @Test
    fun aSingleFiredStepDroppedByPersistenceIsNotAnAlert() =
        runTest {
            repository.storeVerdicts(listOf(modelVerdict(end, fired = true)))

            assertEquals(NOT_AN_ALERT, evaluator().evaluate())
            switches.update { it.copy(persistence = false) }
            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun aMovingWatchMutesTheAlertForTenMinutes() =
        runTest {
            repository.storeVerdicts(
                listOf(modelVerdict(end.minusSeconds(300), motion = HIGH_MOTION), modelVerdict(end, fired = true)),
            )
            switches.update { it.copy(persistence = false) }

            assertEquals(NOT_AN_ALERT, evaluator().evaluate())
            switches.update { it.copy(mute = false) }
            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun aMotionTenMinutesBeforeTheAlertDoesNotMuteIt() =
        runTest {
            repository.storeVerdicts(
                listOf(modelVerdict(end.minusSeconds(600), motion = HIGH_MOTION), modelVerdict(end, fired = true)),
            )
            switches.update { it.copy(persistence = false) }

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun aNewestOffWristVerdictNeverPrompts() =
        runTest {
            firedBurst()
            repository.storeVerdicts(
                listOf(modelVerdict(end.plusSeconds(30), fired = true, onWrist = false)),
            )

            assertEquals(OFF_WRIST, evaluator().evaluate())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun anOffWristVerdictBetweenFiredOnWristOnesBreaksTheRun() =
        runTest {
            switches.update { it.copy(persistence = false, cooldown = false) }
            repository.storeVerdicts(
                listOf(
                    modelVerdict(end.minusSeconds(60), fired = true),
                    modelVerdict(end.minusSeconds(30), fired = true, onWrist = false),
                    modelVerdict(end, fired = true),
                ),
            )

            // The gap makes the newest step a new run, so it is an alert of its own.
            assertEquals(PROMPTED, evaluator().evaluate())
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun anOffWristMotionDoesNotMuteTheAlert() =
        runTest {
            repository.storeVerdicts(
                listOf(
                    modelVerdict(end.minusSeconds(300), motion = HIGH_MOTION, onWrist = false),
                    modelVerdict(end, fired = true),
                ),
            )
            switches.update { it.copy(persistence = false) }

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun quietHoursWrapMidnightAndSilenceTheAlert() =
        runTest {
            switches.update { it.copy(persistence = false) }

            assertEquals(QUIET_HOURS, singleAlertAt(warsaw(2026, 11, 10, 23, 30)))
            assertEquals(QUIET_HOURS, singleAlertAt(warsaw(2026, 11, 10, 6, 59)))
            assertEquals(PROMPTED, singleAlertAt(warsaw(2026, 11, 10, 7, 0)))
        }

    @Test
    fun onlyRecordModeDoesNotSilenceAModelPrompt() =
        runTest {
            firedBurst()
            settings.update { it.copy(onlyRecordMode = true) }

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun threeModelPromptsOfTheDayReachTheDailyLimit() =
        runTest {
            listOf(8, 9, 10).forEach { hour -> repository.onModelPrompted(warsaw(2026, 11, 10, hour, 0)) }
            firedBurst()

            assertEquals(DAILY_LIMIT, evaluator().evaluate())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun alertAndRandomPromptsDoNotCountTowardTheDailyLimit() =
        runTest {
            repository.onAlertPrompted("moment-1", warsaw(2026, 11, 10, 8, 0))
            repository.onAlertPrompted("moment-2", warsaw(2026, 11, 10, 8, 30))
            repository.onRandomPrompted("random-2026-11-10-1", warsaw(2026, 11, 10, 9, 0))
            repository.onModelPrompted(warsaw(2026, 11, 10, 10, 0))
            repository.onModelPrompted(warsaw(2026, 11, 10, 11, 0))
            firedBurst()

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun modelPromptsOfThePreviousDayDoNotCount() =
        runTest {
            listOf(warsaw(2026, 11, 9, 23, 0), warsaw(2026, 11, 9, 23, 15), warsaw(2026, 11, 9, 23, 30))
                .forEach { repository.onModelPrompted(it) }
            firedBurst()

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun theDayIsTheWarsawDayNotTheUtcDay() =
        runTest {
            // 00:30–01:30 Warsaw on 10 November is 23:30–00:30 UTC on 9 November: they belong to the verdict's day.
            listOf(warsaw(2026, 11, 10, 0, 30), warsaw(2026, 11, 10, 1, 0), warsaw(2026, 11, 10, 1, 30))
                .forEach { repository.onModelPrompted(it) }
            firedBurst()

            assertEquals(DAILY_LIMIT, evaluator().evaluate())
        }

    @Test
    fun theDailyLimitDayIsDstSafe() =
        runTest {
            // 29 March 2026 has 23 hours in Warsaw (CET to CEST at 02:00). The verdict is at 20:50 (CEST) and counts
            // the prompts at 00:30 and 01:30 (CET), which a UTC day would drop, and at 19:30 (CEST): three of them.
            val verdict = warsaw(2026, 3, 29, 20, 50)
            listOf(warsaw(2026, 3, 29, 0, 30), warsaw(2026, 3, 29, 1, 30), warsaw(2026, 3, 29, 19, 30))
                .forEach { repository.onModelPrompted(it) }
            firedBurst(last = verdict)
            clock.setTo(verdict.plusSeconds(ONE_MINUTE))

            assertEquals(DAILY_LIMIT, evaluator().evaluate())
        }

    @Test
    fun aRandomPromptTwentyNineMinutesAgoBlocksTheModelPrompt() =
        runTest {
            firedBurst()
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(29)))

            assertEquals(COOLDOWN, evaluator().evaluate())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aRandomPromptThirtyMinutesAgoDoesNotBlockTheModelPrompt() =
        runTest {
            firedBurst()
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(30)))

            assertEquals(PROMPTED, evaluator().evaluate())
        }

    @Test
    fun aSecondEvaluationOfTheSameVerdictIsCooldownAndNotifiesOnce() =
        runTest {
            firedBurst()

            assertEquals(PROMPTED, evaluator().evaluate())
            assertEquals(COOLDOWN, evaluator().evaluate())
            assertEquals(1, poster.shown.size)
        }

    @Test
    fun aVerdictWhoseRowExistsIsNotPromptedAgain() =
        runTest {
            firedBurst()
            val id = "model-${end.toEpochMilli()}"
            repository.responses.value =
                mapOf(
                    id to
                        SurveyResponse(
                            id = id,
                            trigger = SurveyTrigger.MODEL,
                            momentId = null,
                            scheduledAt = end,
                            promptedAt = null,
                            answeredAt = null,
                            updatedAt = null,
                            arousal = null,
                            valence = null,
                        ),
                )

            assertEquals(ALREADY_PROMPTED, evaluator().evaluate())
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun withoutConsentOrPermissionNothingIsPromptedOrRecorded() =
        runTest {
            firedBurst()
            settings.update { it.copy(consents = Consents(notifications = false, sensorData = true)) }
            assertEquals(NOTIFICATIONS_OFF, evaluator().evaluate())

            settings.update { it.copy(consents = Consents(notifications = true, sensorData = true)) }
            poster.allowed = false
            assertEquals(NOTIFICATIONS_OFF, evaluator().evaluate())

            assertTrue(repository.modelPrompts.isEmpty())
            assertTrue(poster.shown.isEmpty())
        }

    private companion object {
        const val ONE_MINUTE: Long = 60
        const val JUST_FRESH_SECONDS: Long = 299
        const val HIGH_MOTION: Double = 11.0
    }
}
