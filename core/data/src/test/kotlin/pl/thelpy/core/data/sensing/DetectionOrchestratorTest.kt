package pl.thelpy.core.data.sensing

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.repository.LocalMomentRepository
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.data.work.DetectionWorker
import pl.thelpy.core.data.work.PendingDetections
import pl.thelpy.core.data.work.WorkManagerDetectionRequester
import pl.thelpy.core.data.work.WorkNames
import pl.thelpy.core.database.model.BaselineEntity
import pl.thelpy.core.database.model.SensorWindowEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.notifications.ThelpyNotifier
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensing.StressDetector
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeLearningPeriodRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Optional

/**
 * T-063 rate limiting with a [pl.thelpy.core.testing.jvm.TestClock] (Monday 2026-03-02, Europe/Warsaw), the real
 * database, the real notifier (Robolectric) and a scripted detector: each test decides where episodes start.
 */
class DetectionOrchestratorTest : DataTest() {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val monday = LocalDate.of(2026, 3, 2)
    private val detector = ScriptedDetector()
    private val settings =
        FakeSettingsRepository(AppSettings(consents = Consents(notifications = true, sensorData = true)))
    private val config = FakeConfigRepository(TestData.config)
    private val arousal = FakeArousalTestRepository()
    private val learning =
        FakeLearningPeriodRepository(LearningPeriod.Completed(monday.minusDays(14), monday.minusDays(7)))
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val orchestrator by lazy {
        DetectionOrchestrator(
            db,
            MomentDetection(db, detector, SignalPipeline(), moments, io),
            learning,
            settings,
            config,
            ThelpyNotifier(app),
            arousal,
            clock,
        )
    }

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun at(
        hour: Int,
        minute: Int,
        date: LocalDate = monday,
    ): Instant = LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(WARSAW_ZONE).toInstant()

    /**
     * An episode starting at [start] (the detector reports only this one), detected 3 minutes later (the clock is
     * moved there).
     */
    private suspend fun episodeAt(start: Instant): List<DetectionOutcome> {
        db.sensorWindowDao().upsertBaseline(BASELINE)
        db.sensorWindowDao().upsertWindows(listOf(window(start)))
        detector.starts.clear()
        detector.starts += start
        val now = start.plus(DETECTION_DELAY)
        clock.setTo(now)
        return orchestrator.run(until = now)
    }

    /** Like [episodeAt], but processed [delay] after the episode started (e.g. after a watch backlog). */
    private suspend fun episodeDetectedAfter(
        start: Instant,
        delay: Duration,
    ): List<DetectionOutcome> {
        db.sensorWindowDao().upsertBaseline(BASELINE)
        db.sensorWindowDao().upsertWindows(listOf(window(start)))
        detector.starts.clear()
        detector.starts += start
        clock.setTo(start.plus(delay))
        return orchestrator.run(until = clock.instant(), changedFrom = start)
    }

    private fun shown(): List<Notification> = notifications.allNotifications

    @Test
    fun anEpisodeBecomesAMomentAndAsksTheP15Question() =
        runTest {
            val outcome = episodeAt(at(14, 32)).single()

            assertTrue(outcome is DetectionOutcome.Prompted)
            val moment = moments.moments.first().single()
            assertEquals(MomentSource.WATCH, moment.source)
            assertEquals(at(14, 32), moment.startedAt)
            val notification = shown().single()
            assertEquals(ThelpyNotifier.CHANNEL_MOMENTS, notification.channelId)
            assertEquals(
                "Twoje ciało było przed chwilą bardziej spięte",
                notification.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString(),
            )
            assertEquals(
                "Chcesz zapisać, co się działo?",
                notification.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString(),
            )
            assertEquals(listOf("Opisz teraz", "Później"), notification.actions.map { it.title.toString() })
            assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
            assertEquals(
                "Masz chwilę?",
                notification.publicVersion.extras
                    .getCharSequence(NotificationCompat.EXTRA_TEXT)
                    .toString(),
            )
        }

    @Test
    fun withoutSensorConsent_nothingIsDetected() =
        runTest {
            // E.g. a detection queued just before the patient turned "Dane z czujników" off (T-072).
            settings.update { it.copy(consents = it.consents.copy(sensorData = false)) }

            assertTrue(episodeAt(at(14, 32)).isEmpty())

            assertTrue(moments.moments.first().isEmpty())
            assertTrue(shown().isEmpty())
        }

    @Test
    fun cooldown_noSecondMomentWithin30MinutesOfAnother() =
        runTest {
            assertTrue(episodeAt(at(10, 0)).single() is DetectionOutcome.Prompted)

            val tooSoon = episodeAt(at(10, 29)).single()
            assertTrue(tooSoon is DetectionOutcome.SkippedCooldown)

            val afterCooldown = episodeAt(at(10, 30)).single()
            assertTrue(afterCooldown is DetectionOutcome.Prompted)
            assertEquals(listOf(at(10, 30), at(10, 0)), moments.moments.first().map { it.startedAt })
            assertEquals(2, shown().size)
        }

    @Test
    fun cooldown_alsoAfterAManualMark() =
        runTest {
            moments.record(MomentSource.MANUAL, at(12, 0))

            assertTrue(episodeAt(at(12, 10)).single() is DetectionOutcome.SkippedCooldown)

            assertEquals(listOf(MomentSource.MANUAL), moments.moments.first().map { it.source })
            assertTrue(shown().isEmpty())
        }

    @Test
    fun dailyLimit_fourthMomentOfTheDayIsSavedSilentlyWithLimit3() =
        runTest {
            val outcomes = listOf(at(9, 0), at(10, 0), at(11, 0), at(12, 0)).map { episodeAt(it).single() }

            assertTrue(outcomes.take(3).all { it is DetectionOutcome.Prompted })
            assertEquals(DetectionOutcome.Silent::class, outcomes[3]::class)
            assertEquals(SilentReason.DAILY_LIMIT, (outcomes[3] as DetectionOutcome.Silent).reason)
            assertEquals(4, moments.moments.first().size)
            assertEquals(3, shown().size)

            // The next day starts a new count.
            assertTrue(episodeAt(at(9, 0, monday.plusDays(1))).single() is DetectionOutcome.Prompted)
        }

    @Test
    fun dailyLimit_patientOverrideOfZeroMeansNeverAsk() =
        runTest {
            settings.update { it.copy(momentPromptLimit = 0) }

            assertEquals(SilentReason.DAILY_LIMIT, silentReason(episodeAt(at(15, 0))))
            assertEquals(1, moments.moments.first().size)
        }

    @Test
    fun quietHours_momentIsSavedSilently() =
        runTest {
            // Config default 22:00–07:00.
            assertEquals(SilentReason.QUIET_HOURS, silentReason(episodeAt(at(22, 30))))
            assertEquals(SilentReason.QUIET_HOURS, silentReason(episodeAt(at(6, 40, monday.plusDays(1)))))
            assertTrue(episodeAt(at(7, 10, monday.plusDays(1))).single() is DetectionOutcome.Prompted)

            assertEquals(3, moments.moments.first().size)
            assertEquals(1, shown().size)
        }

    @Test
    fun quietHours_patientOverrideWinsOverTheConfig() =
        runTest {
            settings.update { it.copy(quietHoursStart = LocalTime.of(13, 0), quietHoursEnd = LocalTime.of(15, 0)) }

            assertEquals(SilentReason.QUIET_HOURS, silentReason(episodeAt(at(13, 30))))
            assertTrue(episodeAt(at(22, 30)).single() is DetectionOutcome.Prompted)
        }

    @Test
    fun onlyAPromptedMoment_isRecordedAsAnAlertPrompt() =
        runTest {
            episodeAt(at(14, 32))
            assertEquals(
                listOf(
                    moments.moments
                        .first()
                        .single()
                        .id,
                ),
                arousal.alertPrompts,
            )

            // Saved silently ("only record"): no notification, so no ALERT prompt either.
            settings.update { it.copy(onlyRecordMode = true) }
            episodeAt(at(16, 0))
            assertEquals(1, arousal.alertPrompts.size)
        }

    @Test
    fun onlyRecordMode_isAlwaysSilent() =
        runTest {
            settings.update { it.copy(onlyRecordMode = true) }

            assertEquals(SilentReason.ONLY_RECORD, silentReason(episodeAt(at(11, 0))))
            assertEquals(1, moments.moments.first().size)
            assertTrue(shown().isEmpty())
        }

    @Test
    fun learningPeriod_noAutomaticMoments() =
        runTest {
            learning.stateFlow.value = LearningPeriod.InProgress(monday.minusDays(2), monday.plusDays(5))
            assertEquals(emptyList<Any>(), episodeAt(at(11, 0)))

            learning.stateFlow.value = LearningPeriod.NotStarted
            assertEquals(emptyList<Any>(), episodeAt(at(12, 0)))

            assertEquals(emptyList<Any>(), moments.moments.first())
            assertTrue(shown().isEmpty())
        }

    @Test
    fun learningPeriodEnded_theSameEpisodeIsDetected() =
        runTest {
            learning.stateFlow.value = LearningPeriod.InProgress(monday.minusDays(2), monday.plusDays(5))
            assertEquals(emptyList<Any>(), episodeAt(at(11, 0)))

            learning.stateFlow.value = LearningPeriod.Completed(monday.minusDays(7), monday)
            assertTrue(orchestrator.run(clock.instant()).single() is DetectionOutcome.Prompted)
        }

    @Test
    fun anOldEpisodeFromALateWatchSyncIsSavedSilently() =
        runTest {
            val start = at(11, 0)
            db.sensorWindowDao().upsertBaseline(BASELINE)
            db.sensorWindowDao().upsertWindows(listOf(window(start)))
            detector.starts += start
            clock.setTo(start.plus(Duration.ofMinutes(61)))

            assertEquals(SilentReason.STALE, silentReason(orchestrator.run(clock.instant())))
        }

    @Test
    fun maxPromptAge_isThreeWatchSendIntervals_15Minutes() =
        runTest {
            assertEquals(Duration.ofMinutes(15), DetectionOrchestrator.MAX_PROMPT_AGE)
            assertEquals(
                DetectionOrchestrator.WATCH_SEND_INTERVAL.multipliedBy(3),
                DetectionOrchestrator.MAX_PROMPT_AGE,
            )

            // 15 minutes old when processed (e.g. one missed watch flush): still "przed chwilą".
            assertTrue(episodeDetectedAfter(at(10, 0), Duration.ofMinutes(15)).single() is DetectionOutcome.Prompted)
            // One minute more is a backlog: saved silently.
            assertEquals(SilentReason.STALE, silentReason(episodeDetectedAfter(at(11, 0), Duration.ofMinutes(16))))

            assertEquals(2, moments.moments.first().size)
            assertEquals(1, shown().size)
        }

    @Test
    fun momentsAreTimestampedWithTheirWindowTime_notTheProcessingTime() =
        runTest {
            val outcome = episodeDetectedAfter(at(8, 30), Duration.ofHours(5)).single()

            assertEquals(at(8, 30), (outcome as DetectionOutcome.Silent).moment.startedAt)
            assertEquals(listOf(at(8, 30)), moments.moments.first().map { it.startedAt })
        }

    @Test
    fun quietHours_areEvaluatedOnTheMomentsOwnTime() =
        runTest {
            // W-005 (changed from T-063, which checked the time of processing): config quiet hours 22:00–07:00.
            // Started 21:55, processed 22:05 (inside the quiet hours): the moment itself was not quiet → asks.
            assertTrue(episodeDetectedAfter(at(21, 55), Duration.ofMinutes(10)).single() is DetectionOutcome.Prompted)
            // Started 06:55, processed 07:05 (after the quiet hours): the moment was quiet → silent.
            assertEquals(
                SilentReason.QUIET_HOURS,
                silentReason(episodeDetectedAfter(at(6, 55, monday.plusDays(1)), Duration.ofMinutes(10))),
            )

            assertEquals(1, shown().size)
        }

    @Test
    fun dailyLimit_countsTheMomentsOwnWarsawDay() =
        runTest {
            settings.update { it.copy(quietHoursStart = LocalTime.MIDNIGHT, quietHoursEnd = LocalTime.MIDNIGHT) }
            listOf(at(9, 0), at(10, 0), at(11, 0)).forEach {
                assertTrue(episodeAt(it).single() is DetectionOutcome.Prompted)
            }

            // Started on Monday 23:55, processed on Tuesday 00:05: Monday's limit (3) applies, not Tuesday's count.
            assertEquals(
                SilentReason.DAILY_LIMIT,
                silentReason(episodeDetectedAfter(at(23, 55), Duration.ofMinutes(10))),
            )
            // A moment of Tuesday starts a new count.
            assertTrue(episodeAt(at(0, 40, monday.plusDays(1))).single() is DetectionOutcome.Prompted)
            assertEquals(4, shown().size)
        }

    @Test
    fun aBacklogIsHandledInWindowOrderWithCooldownAndLimitOnTheMomentsTime() =
        runTest {
            settings.update { it.copy(quietHoursStart = LocalTime.MIDNIGHT, quietHoursEnd = LocalTime.MIDNIGHT) }
            db.sensorWindowDao().upsertBaseline(BASELINE)
            // Five episodes of one morning, synced together in the afternoon (the detector reports them unordered).
            val starts = listOf(at(10, 0), at(8, 0), at(8, 20), at(9, 0), at(11, 0))
            db.sensorWindowDao().upsertWindows(starts.map { window(it) })
            detector.starts += starts
            clock.setTo(at(15, 0))

            val outcomes = orchestrator.run(until = clock.instant(), changedFrom = at(7, 0))

            // 08:20 is within 30 min of 08:00 (by their own times); the 4th stored moment of the day hits the limit,
            // but every one of them is older than 15 min anyway: nothing asks.
            assertEquals(
                listOf(at(8, 0), at(8, 20), at(9, 0), at(10, 0), at(11, 0)),
                outcomes.map {
                    when (it) {
                        is DetectionOutcome.SkippedCooldown -> it.candidate.startedAt
                        is DetectionOutcome.Silent -> it.moment.startedAt
                        is DetectionOutcome.Prompted -> it.moment.startedAt
                    }
                },
            )
            assertTrue(outcomes[1] is DetectionOutcome.SkippedCooldown)
            assertEquals(
                listOf(SilentReason.STALE, SilentReason.STALE, SilentReason.STALE, SilentReason.DAILY_LIMIT),
                outcomes.filterIsInstance<DetectionOutcome.Silent>().map { it.reason },
            )
            assertEquals(4, moments.moments.first().size)
            assertTrue(shown().isEmpty())
        }

    @Test
    fun aRunCoversTheWholeChangedRange_notOnlyTheLastLookback() =
        runTest {
            db.sensorWindowDao().upsertBaseline(BASELINE)
            val old = at(7, 30)
            db.sensorWindowDao().upsertWindows(listOf(window(old)))
            detector.starts += old
            clock.setTo(at(12, 0))

            // `until` alone looks back MomentDetection.LOOKBACK (2 h) and misses the 07:30 episode.
            assertEquals(emptyList<Any>(), orchestrator.run(until = clock.instant()))
            assertEquals(SilentReason.STALE, silentReason(orchestrator.run(clock.instant(), changedFrom = old)))
        }

    @Test
    fun withoutNotificationConsentOrPermission_isSilent() =
        runTest {
            settings.update { it.copy(consents = it.consents.copy(notifications = false)) }
            assertEquals(SilentReason.NOTIFICATIONS_OFF, silentReason(episodeAt(at(11, 0))))

            settings.update { it.copy(consents = it.consents.copy(notifications = true)) }
            shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            assertEquals(SilentReason.NOTIFICATIONS_OFF, silentReason(episodeAt(at(12, 0))))

            assertEquals(2, moments.moments.first().size)
            assertTrue(shown().isEmpty())
        }

    @Test
    fun momentsWidgetOffOrTherapyEnded_isSilent() =
        runTest {
            config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.WELLBEING_RATING))
            assertEquals(SilentReason.MOMENTS_UNAVAILABLE, silentReason(episodeAt(at(11, 0))))

            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            assertEquals(SilentReason.MOMENTS_UNAVAILABLE, silentReason(episodeAt(at(12, 0))))

            assertTrue(shown().isEmpty())
        }

    @Test
    fun rerunningOverTheSameRange_neitherDuplicatesNorAsksAgain() =
        runTest {
            episodeAt(at(16, 0))

            assertEquals(emptyList<Any>(), orchestrator.run(clock.instant()))
            assertEquals(emptyList<Any>(), orchestrator.run(clock.instant().plusSeconds(60)))

            assertEquals(1, moments.moments.first().size)
            assertEquals(1, shown().size)
        }

    @Test
    fun detectionWorker_runsTheOrchestratorUpToItsInput() =
        runTest {
            val start = at(14, 0)
            db.sensorWindowDao().upsertBaseline(BASELINE)
            db.sensorWindowDao().upsertWindows(listOf(window(start)))
            detector.starts += start
            clock.setTo(start.plus(DETECTION_DELAY))

            assertEquals(ListenableWorker.Result.success(), worker(inputUntil = null).doWork())
            assertEquals(emptyList<Any>(), moments.moments.first())

            assertEquals(ListenableWorker.Result.success(), worker(inputUntil = clock.instant()).doWork())
            assertEquals(listOf(start), moments.moments.first().map { it.startedAt })
            assertEquals(1, shown().size)
        }

    @Test
    fun detectionRequester_enqueuesUniqueLocalWork() =
        runTest {
            WorkManagerTestInitHelper.initializeTestWorkManager(
                app,
                Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
            )
            val workManager = WorkManager.getInstance(app)
            WorkManagerDetectionRequester(workManager, PendingDetections(), Optional.empty())
                .requestDetection(at(9, 58), at(10, 0))

            val work = workManager.getWorkInfosForUniqueWork(WorkNames.DETECTION).get().single()
            assertTrue(WorkNames.TAG in work.tags)
            assertEquals(NetworkType.NOT_REQUIRED, work.constraints.requiredNetworkType)
        }

    @Test
    fun detectionRequester_withTheModelDetector_enqueuesNothing() =
        runTest {
            // D-104: with the real watch the on-watch model makes the moments; the threshold detector stays idle.
            WorkManagerTestInitHelper.initializeTestWorkManager(
                app,
                Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
            )
            val workManager = WorkManager.getInstance(app)
            val pending = PendingDetections()
            WorkManagerDetectionRequester(workManager, pending, Optional.of(MomentDetector.MODEL))
                .requestDetection(at(9, 58), at(10, 0))

            assertTrue(workManager.getWorkInfosForUniqueWork(WorkNames.DETECTION).get().isEmpty())
            assertEquals(0, pending.size)
        }

    @Test
    fun modelAlert_becomesAWatchMomentNamedAfterTheModelAndAsks() =
        runTest {
            clock.setTo(at(14, 33))

            assertTrue(orchestrator.onModelAlert(at(14, 32), MODEL))

            val moment = moments.moments.first().single()
            assertEquals(MomentSource.WATCH, moment.source)
            assertEquals(at(14, 32), moment.startedAt)
            assertEquals("model:$MODEL", moment.detectorVersion)
            assertEquals(1, shown().size)
        }

    @Test
    fun modelAlert_duringTheLearningPeriod_stillBecomesAMoment() =
        runTest {
            // The model brings its own baseline: no 7-day learning period (D-104).
            learning.stateFlow.value = LearningPeriod.InProgress(monday.minusDays(2), monday.plusDays(5))
            clock.setTo(at(11, 1))

            assertTrue(orchestrator.onModelAlert(at(11, 0), MODEL))
            assertEquals(1, moments.moments.first().size)
        }

    @Test
    fun modelAlert_keepsTheMomentRules_cooldownAndQuietHours() =
        runTest {
            clock.setTo(at(14, 11))
            assertTrue(orchestrator.onModelAlert(at(14, 0), MODEL))
            // Ten minutes later: inside the 30 min cooldown, no second moment.
            assertFalse(orchestrator.onModelAlert(at(14, 10), MODEL))
            assertEquals(1, moments.moments.first().size)

            // 23:30 is in the config's quiet hours (22:00–07:00): stored, not asked.
            clock.setTo(at(23, 31))
            assertTrue(orchestrator.onModelAlert(at(23, 30), MODEL))
            assertEquals(2, moments.moments.first().size)
            assertEquals(1, shown().size)
        }

    @Test
    fun modelAlert_twiceForTheSameTime_storesOneMoment() =
        runTest {
            clock.setTo(at(15, 1))

            assertTrue(orchestrator.onModelAlert(at(15, 0), MODEL))
            assertFalse(orchestrator.onModelAlert(at(15, 0), MODEL))

            assertEquals(1, moments.moments.first().size)
            assertEquals(1, shown().size)
        }

    @Test
    fun modelAlert_withoutTheSensorDataConsent_storesNothing() =
        runTest {
            settings.update { it.copy(consents = it.consents.copy(sensorData = false)) }
            clock.setTo(at(15, 1))

            assertFalse(orchestrator.onModelAlert(at(15, 0), MODEL))
            assertTrue(moments.moments.first().isEmpty())
        }

    private fun worker(inputUntil: Instant?): DetectionWorker {
        val factory =
            object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker = DetectionWorker(appContext, workerParameters, orchestrator, PendingDetections())
            }
        val input = inputUntil?.let { workDataOf(DetectionWorker.KEY_UNTIL_MILLIS to it.toEpochMilli()) } ?: Data.EMPTY
        return TestListenableWorkerBuilder<DetectionWorker>(app)
            .setWorkerFactory(factory)
            .setInputData(input)
            .build()
    }

    private fun silentReason(outcomes: List<DetectionOutcome>): SilentReason? =
        (outcomes.single() as? DetectionOutcome.Silent)?.reason

    /** Returns one candidate per scripted start that falls into the windows it is given. */
    private class ScriptedDetector : StressDetector {
        val starts = mutableListOf<Instant>()
        override val version: String = "scripted-1"

        override fun computeBaseline(history: List<SensorWindow>): Baseline? = null

        override fun detect(
            windows: List<SensorWindow>,
            baseline: Baseline,
        ): List<MomentCandidate> {
            val inRange = windows.map { it.windowStart }.toSet()
            return starts
                .filter { it in inRange }
                .sorted()
                .map { MomentCandidate(it, it.plusSeconds(90), confidence = 0.6, detectorVersion = version) }
        }
    }

    private companion object {
        /** The on-watch model as the ingest names it (`<id>@<version>`). */
        const val MODEL = "app_field@step7-2026-11-25"
        val DETECTION_DELAY: Duration = Duration.ofMinutes(3)
        val BASELINE =
            BaselineEntity(
                computedAt = Instant.parse("2026-02-23T00:00:00Z"),
                rmssdMedian = 35.0,
                rmssdMad = 6.0,
                hrMedian = 75.0,
                hrMad = 3.0,
                daysOfData = 7,
            )

        fun window(start: Instant) =
            SensorWindowEntity(start, rmssd = 20.0, meanHr = 90.0, edaLevel = null, motion = 0.01, valid = true)
    }
}
