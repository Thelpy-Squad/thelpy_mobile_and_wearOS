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
import pl.thelpy.app.debug.model.ModelPromptOutcome.NO_CANDIDATE
import pl.thelpy.app.debug.model.ModelPromptOutcome.OFF
import pl.thelpy.app.debug.model.ModelPromptOutcome.PROMPTED
import pl.thelpy.app.debug.model.ModelPromptOutcome.QUIET_HOURS
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * The MODEL prompt decision (spec §5.5) per message: the candidates are the verdicts the message inserted, the newest
 * kept alert is the one decided, and one test per outcome in the order of the checks. Times are Warsaw wall clock in
 * November (CET) unless a test says otherwise.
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

    /** The app clock and the phone's real clock; both are the test clock unless a test moves one of them. */
    private fun evaluator(
        appClock: Clock = clock,
        realClock: Clock = clock,
    ): ModelPromptEvaluator =
        ModelPromptEvaluator(
            repository,
            switches,
            PersonalOffsetSource(repository, switches, appClock),
            settings,
            config,
            poster,
            appClock,
            realClock,
        )

    /** Stores one message as the ingest does and returns the times it inserted. */
    private suspend fun store(verdicts: List<ModelVerdict>): List<Instant> = repository.storeVerdicts(verdicts).inserted

    /** Three fired steps; the last one is the first step the persistence filter keeps. */
    private fun burst(last: Instant = end): List<ModelVerdict> =
        listOf(
            modelVerdict(last.minusSeconds(60), fired = true),
            modelVerdict(last.minusSeconds(30), fired = true),
            modelVerdict(last, fired = true),
        )

    /** Forgets the stored verdicts and rows, then judges one fired step at [time] with the persistence filter off. */
    private suspend fun singleAlertAt(time: Instant): ModelPromptOutcome {
        repository.verdicts.value = emptyMap()
        repository.responses.value = emptyMap()
        val inserted = store(listOf(modelVerdict(time, fired = true)))
        clock.setTo(time.plusSeconds(ONE_MINUTE))
        return evaluator().evaluate(inserted)
    }

    @Test
    fun noInsertedVerdictGivesNoCandidate() =
        runTest {
            assertEquals(NO_CANDIDATE, evaluator().evaluate(emptyList()))
        }

    @Test
    fun switchOffGivesOffEvenForAnAlert() =
        runTest {
            val inserted = store(burst())
            switches.update { it.copy(notifications = false) }

            assertEquals(OFF, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aKeptAlertPromptsOnceWithTheVerdictRowId() =
        runTest {
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
            assertEquals(listOf(end), repository.modelPrompts)
        }

    @Test
    fun verdictFourMinutesFiftyNineSecondsOldPrompts() =
        runTest {
            val inserted = store(burst())
            clock.setTo(end.plusSeconds(JUST_FRESH_SECONDS))

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun verdictFiveMinutesOneSecondOldIsNoCandidate() =
        runTest {
            val inserted = store(burst())
            clock.setTo(end.plusSeconds(JUST_FRESH_SECONDS + 2))

            assertEquals(NO_CANDIDATE, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aWatchClockAheadOfThePhoneGivesNoCandidate() =
        runTest {
            val inserted = store(listOf(modelVerdict(end, fired = true)))
            clock.setTo(end.minusSeconds(JUST_FRESH_SECONDS + 2))

            assertEquals(NO_CANDIDATE, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aDebugClockADayAheadStillPromptsForAFreshVerdict() =
        runTest {
            // The app clock is a day ahead, the phone's real time one minute after the verdict: the verdict is fresh.
            val inserted = store(burst())
            val appClock = TestClock(end.plus(Duration.ofDays(1)))
            val realClock = TestClock(end.plusSeconds(ONE_MINUTE))

            assertEquals(PROMPTED, evaluator(appClock, realClock).evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun aDebugClockADayBehindStillPromptsForAFreshVerdict() =
        runTest {
            val inserted = store(burst())
            val appClock = TestClock(end.minus(Duration.ofDays(1)))
            val realClock = TestClock(end.plusSeconds(ONE_MINUTE))

            assertEquals(PROMPTED, evaluator(appClock, realClock).evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun anEraseDuringTheDecisionPostsNothing() =
        runTest {
            val inserted = store(burst())
            // The delete-all ran after the decision started: its insert is refused, so no row and no notification.
            val erased =
                object : ArousalTestRepository by repository {
                    override suspend fun onModelPrompted(t: Instant): Boolean = false
                }
            val personal = PersonalOffsetSource(erased, switches, clock)
            val decision = ModelPromptEvaluator(erased, switches, personal, settings, config, poster, clock, clock)

            assertEquals(ALREADY_PROMPTED, decision.evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
            assertTrue(repository.modelPrompts.isEmpty())
        }

    @Test
    fun aResentMessageGivesNoCandidateAndNoSecondPrompt() =
        runTest {
            val first = store(burst())
            assertEquals(PROMPTED, evaluator().evaluate(first))

            // The watch resent the message: the store inserts nothing, so nothing is decided again.
            val resent = store(burst())
            assertEquals(emptyList<Instant>(), resent)
            assertEquals(NO_CANDIDATE, evaluator().evaluate(resent))
            assertEquals(1, poster.shown.size)
        }

    @Test
    fun insertedVerdictsOnlyOfAnOldBacklogGiveNoCandidate() =
        runTest {
            switches.update { it.copy(persistence = false) }
            val inserted = store(listOf(modelVerdict(end.minusSeconds(600), fired = true)))

            assertEquals(NO_CANDIDATE, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun offWristVerdictsOnlyGiveNoCandidate() =
        runTest {
            val inserted = store(listOf(modelVerdict(end, fired = true, onWrist = false)))

            assertEquals(NO_CANDIDATE, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aSingleFiredStepDroppedByPersistenceIsNotAnAlert() =
        runTest {
            val inserted = store(listOf(modelVerdict(end, fired = true)))

            assertEquals(NOT_AN_ALERT, evaluator().evaluate(inserted))
            switches.update { it.copy(persistence = false) }
            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun aMovingWatchMutesTheAlertForTenMinutes() =
        runTest {
            val inserted =
                store(
                    listOf(
                        modelVerdict(end.minusSeconds(300), motion = HIGH_MOTION),
                        modelVerdict(end, fired = true),
                    ),
                )
            switches.update { it.copy(persistence = false) }

            assertEquals(NOT_AN_ALERT, evaluator().evaluate(inserted))
            switches.update { it.copy(mute = false) }
            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun aMotionTenMinutesBeforeTheAlertDoesNotMuteIt() =
        runTest {
            val inserted =
                store(
                    listOf(
                        modelVerdict(end.minusSeconds(600), motion = HIGH_MOTION),
                        modelVerdict(end, fired = true),
                    ),
                )
            switches.update { it.copy(persistence = false) }

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun anOffWristNewestVerdictIsNotACandidateAndDoesNotHideTheKeptAlert() =
        runTest {
            val inserted =
                store(burst() + modelVerdict(end.plusSeconds(30), fired = true, onWrist = false))

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun anOffWristVerdictBetweenFiredOnWristOnesBreaksTheRun() =
        runTest {
            switches.update { it.copy(persistence = false, cooldown = false) }
            val inserted =
                store(
                    listOf(
                        modelVerdict(end.minusSeconds(60), fired = true),
                        modelVerdict(end.minusSeconds(30), fired = true, onWrist = false),
                        modelVerdict(end, fired = true),
                    ),
                )

            // The gap makes the newest step a new run, so it is an alert of its own.
            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun anOffWristMotionDoesNotMuteTheAlert() =
        runTest {
            val inserted =
                store(
                    listOf(
                        modelVerdict(end.minusSeconds(300), motion = HIGH_MOTION, onWrist = false),
                        modelVerdict(end, fired = true),
                    ),
                )
            switches.update { it.copy(persistence = false) }

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun aBacklogMessagePromptsForItsKeptAlertEvenWhenANewerVerdictIsNot() =
        runTest {
            // Four fresh steps in one message; the only rising edge is the second one (t2).
            switches.update { it.copy(persistence = false) }
            val inserted =
                store(
                    listOf(
                        modelVerdict(end.minusSeconds(90)),
                        modelVerdict(end.minusSeconds(60), fired = true),
                        modelVerdict(end.minusSeconds(30), fired = true),
                        modelVerdict(end),
                    ),
                )

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.minusSeconds(60).toEpochMilli()}"), poster.shown)
            assertEquals(listOf(end.minusSeconds(60)), repository.modelPrompts)
        }

    @Test
    fun twoKeptAlertsInOneMessagePromptOnlyForTheNewerOne() =
        runTest {
            switches.update { it.copy(persistence = false, cooldown = false) }
            val inserted =
                store(listOf(modelVerdict(end.minusSeconds(120), fired = true), modelVerdict(end, fired = true)))

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
            assertEquals(listOf(end), repository.modelPrompts)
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
    fun quietHoursBlockTheAlertWithBothGateSwitchesOffAndWithBothOn() =
        runTest {
            switches.update { it.copy(persistence = false) }
            assertEquals(QUIET_HOURS, singleAlertAt(warsaw(2026, 11, 10, 23, 30)))

            switches.update { it.copy(dailyLimit = true, surveyGap = true) }
            assertEquals(QUIET_HOURS, singleAlertAt(warsaw(2026, 11, 10, 23, 30)))
        }

    @Test
    fun onlyRecordModeDoesNotSilenceAModelPrompt() =
        runTest {
            val inserted = store(burst())
            settings.update { it.copy(onlyRecordMode = true) }

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun threeModelPromptsOfTheDayReachTheDailyLimit() =
        runTest {
            switches.update { it.copy(dailyLimit = true) }
            listOf(8, 9, 10).forEach { hour -> repository.onModelPrompted(warsaw(2026, 11, 10, hour, 0)) }
            val inserted = store(burst())

            assertEquals(DAILY_LIMIT, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun withTheDailyLimitSwitchOffThreeModelPromptsDoNotStopTheModelPrompt() =
        runTest {
            listOf(8, 9, 10).forEach { hour -> repository.onModelPrompted(warsaw(2026, 11, 10, hour, 0)) }
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun alertAndRandomPromptsDoNotCountTowardTheDailyLimit() =
        runTest {
            switches.update { it.copy(dailyLimit = true) }
            repository.onAlertPrompted("moment-1", warsaw(2026, 11, 10, 8, 0))
            repository.onAlertPrompted("moment-2", warsaw(2026, 11, 10, 8, 30))
            repository.onRandomPrompted("random-2026-11-10-1", warsaw(2026, 11, 10, 9, 0))
            repository.onModelPrompted(warsaw(2026, 11, 10, 10, 0))
            repository.onModelPrompted(warsaw(2026, 11, 10, 11, 0))
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun modelPromptsOfThePreviousDayDoNotCount() =
        runTest {
            switches.update { it.copy(dailyLimit = true) }
            listOf(warsaw(2026, 11, 9, 23, 0), warsaw(2026, 11, 9, 23, 15), warsaw(2026, 11, 9, 23, 30))
                .forEach { repository.onModelPrompted(it) }
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun theDayIsTheWarsawDayNotTheUtcDay() =
        runTest {
            switches.update { it.copy(dailyLimit = true) }
            // 00:30–01:30 Warsaw on 10 November is 23:30–00:30 UTC on 9 November: they belong to the verdict's day.
            listOf(warsaw(2026, 11, 10, 0, 30), warsaw(2026, 11, 10, 1, 0), warsaw(2026, 11, 10, 1, 30))
                .forEach { repository.onModelPrompted(it) }
            val inserted = store(burst())

            assertEquals(DAILY_LIMIT, evaluator().evaluate(inserted))
        }

    @Test
    fun theDailyLimitDayIsDstSafe() =
        runTest {
            switches.update { it.copy(dailyLimit = true) }
            // 29 March 2026 has 23 hours in Warsaw (CET to CEST at 02:00). The verdict is at 20:50 (CEST) and counts
            // the prompts at 00:30 and 01:30 (CET), which a UTC day would drop, and at 19:30 (CEST): three of them.
            val verdict = warsaw(2026, 3, 29, 20, 50)
            listOf(warsaw(2026, 3, 29, 0, 30), warsaw(2026, 3, 29, 1, 30), warsaw(2026, 3, 29, 19, 30))
                .forEach { repository.onModelPrompted(it) }
            val inserted = store(burst(last = verdict))
            clock.setTo(verdict.plusSeconds(ONE_MINUTE))

            assertEquals(DAILY_LIMIT, evaluator().evaluate(inserted))
        }

    @Test
    fun aRandomPromptTwentyNineMinutesAgoBlocksTheModelPrompt() =
        runTest {
            switches.update { it.copy(surveyGap = true) }
            val inserted = store(burst())
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(29)))

            assertEquals(COOLDOWN, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aRandomPromptThirtyMinutesAgoDoesNotBlockTheModelPrompt() =
        runTest {
            switches.update { it.copy(surveyGap = true) }
            val inserted = store(burst())
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(30)))

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun withTheSurveyGapSwitchOffARandomPromptTwentyNineMinutesAgoDoesNotBlock() =
        runTest {
            val inserted = store(burst())
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(29)))

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun bothSwitchesOffAModelPromptAfterTheLimitAndAMinuteAfterAnotherSurveyIsPrompted() =
        runTest {
            listOf(8, 9, 10).forEach { hour -> repository.onModelPrompted(warsaw(2026, 11, 10, hour, 0)) }
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(1)))
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
        }

    @Test
    fun bothSwitchesOnTheLimitReachedGivesDailyLimit() =
        runTest {
            switches.update { it.copy(dailyLimit = true, surveyGap = true) }
            listOf(8, 9, 10).forEach { hour -> repository.onModelPrompted(warsaw(2026, 11, 10, hour, 0)) }
            val inserted = store(burst())

            assertEquals(DAILY_LIMIT, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun bothSwitchesOnUnderTheLimitAPromptTwentyNineMinutesAgoGivesCooldown() =
        runTest {
            switches.update { it.copy(dailyLimit = true, surveyGap = true) }
            repository.onModelPrompted(warsaw(2026, 11, 10, 8, 0))
            repository.onRandomPrompted("random-2026-11-10-1", clock.instant().minus(Duration.ofMinutes(29)))
            val inserted = store(burst())

            assertEquals(COOLDOWN, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun aSecondEvaluationOfTheSameVerdictIsCooldownAndNotifiesOnce() =
        runTest {
            switches.update { it.copy(surveyGap = true) }
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(COOLDOWN, evaluator().evaluate(inserted))
            assertEquals(1, poster.shown.size)
        }

    @Test
    fun withTheSurveyGapSwitchOffASecondEvaluationOfTheSameVerdictIsAlreadyPromptedAndNotifiesOnce() =
        runTest {
            val inserted = store(burst())

            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(ALREADY_PROMPTED, evaluator().evaluate(inserted))
            assertEquals(1, poster.shown.size)
        }

    @Test
    fun aVerdictWhoseRowExistsIsNotPromptedAgain() =
        runTest {
            val inserted = store(burst())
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

            assertEquals(ALREADY_PROMPTED, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun withoutConsentOrPermissionNothingIsPromptedOrRecorded() =
        runTest {
            val inserted = store(burst())
            settings.update { it.copy(consents = Consents(notifications = false, sensorData = true)) }
            assertEquals(NOTIFICATIONS_OFF, evaluator().evaluate(inserted))

            settings.update { it.copy(consents = Consents(notifications = true, sensorData = true)) }
            poster.allowed = false
            assertEquals(NOTIFICATIONS_OFF, evaluator().evaluate(inserted))

            assertTrue(repository.modelPrompts.isEmpty())
            assertTrue(poster.shown.isEmpty())
        }

    /** Twenty labelled surveys well before [end], and the stored fit of [offset] at [fitTime] (ready, frozen). */
    private suspend fun fittedOn(
        fitTime: Instant,
        offset: Double = FITTED_OFFSET,
    ) {
        repository.responses.value =
            (0 until PersonalOffset.N_SURVEYS).associate { index ->
                val refAt = end.minus(Duration.ofHours(LABELS_HOURS_BEFORE_END + index.toLong()))
                val survey = answeredRandomSurvey(index, refAt)
                survey.id to survey
            }
        switches.savePersonalFit(StoredPersonalFit(offset, fitTime.toEpochMilli(), PersonalOffset.N_SURVEYS))
    }

    /** Three steps the watch did not fire (p = 0.4), the last at [end]: only the personal offset can make an alert. */
    private fun unfiredBurst(): List<ModelVerdict> =
        listOf(60L, 30L, 0L).map { before ->
            modelVerdict(end.minusSeconds(before), fired = false).copy(probability = UNFIRED_P)
        }

    @Test
    fun aFittedOffsetPromptsABurstTheWatchDidNotFire() =
        runTest {
            fittedOn(fitTime = end.minus(Duration.ofMinutes(FIT_BEFORE_MINUTES)))
            switches.update { it.copy(personal = true) }
            val inserted = store(unfiredBurst())

            // p = 0.4 is logit -0.41; the offset 2.0 lifts each step to 0.83, over the 0.51 threshold.
            assertEquals(PROMPTED, evaluator().evaluate(inserted))
            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun withThePersonalSwitchOffTheSameBurstIsNotAnAlert() =
        runTest {
            fittedOn(fitTime = end.minus(Duration.ofMinutes(FIT_BEFORE_MINUTES)))
            val inserted = store(unfiredBurst())

            assertEquals(NOT_AN_ALERT, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun stepsAtOrBeforeTheFitTimeKeepTheWatchFlag() =
        runTest {
            fittedOn(fitTime = end)
            switches.update { it.copy(personal = true) }
            val inserted = store(unfiredBurst())

            assertEquals(NOT_AN_ALERT, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    @Test
    fun withThePersonalSwitchOnButNoFitYetTheWatchFlagStands() =
        runTest {
            switches.update { it.copy(personal = true) }
            val inserted = store(unfiredBurst())

            assertEquals(NOT_AN_ALERT, evaluator().evaluate(inserted))
            assertTrue(poster.shown.isEmpty())
        }

    private companion object {
        const val ONE_MINUTE: Long = 60
        const val JUST_FRESH_SECONDS: Long = 299
        const val HIGH_MOTION: Double = 11.0
        const val UNFIRED_P: Double = 0.4
        const val FITTED_OFFSET: Double = 2.0
        const val LABELS_HOURS_BEFORE_END: Long = 24
        const val FIT_BEFORE_MINUTES: Long = 5
    }
}
