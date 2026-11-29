package pl.thelpy.core.data.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.MomentPromptSettings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.notifications.ReminderAlarm
import pl.thelpy.core.notifications.ThelpyNotifier
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeTaskRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** [DefaultReminders] and [CompletingTaskDoneHandler] on fakes, with the real notifier and alarm (Robolectric). */
@RunWith(AndroidJUnit4::class)
class RemindersTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val clock = TestClock() // Monday 2026-03-02 09:00 Warsaw
    private val monday = LocalDate.of(2026, 3, 2)
    private val breathing = TestData.tasks[0] // daily, reminder 21:00
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(notifications = true)))
    private val config = FakeConfigRepository(TestData.config)
    private val tasks = FakeTaskRepository(TestData.tasks)
    private val ratings = FakeRatingRepository()
    private val notifier = ThelpyNotifier(app)
    private val alarm = ReminderAlarm(app)
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val dispatcher = UnconfinedTestDispatcher()
    private val arousal = FakeArousalTestRepository(enabled = false)
    private val reminders =
        DefaultReminders(
            settings,
            config,
            tasks,
            ratings,
            arousal,
            InstallDateSource {
                null
            },
            notifier,
            alarm,
            clock,
            dispatcher,
        )

    /** Arousal test on, installed 30 days before [monday] (three prompts a day). */
    private val install = monday.minusDays(30)
    private val planned =
        RandomSurveyPlanner.plan(
            monday,
            install,
            MomentPromptSettings.resolve(AppSettings(), TestData.config.momentDefaults),
            RandomSurveyPlanner.SEED,
        )

    private fun remindersWithArousalTest(prompts: FakeArousalTestRepository): DefaultReminders =
        DefaultReminders(
            settings,
            config,
            tasks,
            ratings,
            prompts,
            InstallDateSource {
                install
            },
            notifier,
            alarm,
            clock,
            dispatcher,
        )

    @Before
    fun grantPermission() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun nextAlarm(): Instant? = alarms.peekNextScheduledAlarm()?.let { Instant.ofEpochMilli(it.triggerAtMs) }

    private fun shownTitles(): List<String> =
        notifications.allNotifications.map { it.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString() }

    @Test
    fun reschedule_aimsAtTheNextReminder() =
        runTest(dispatcher) {
            reminders.reschedule()
            assertEquals(Instant.parse("2026-03-02T19:00:00Z"), nextAlarm())

            clock.setTo(LocalDateTime.of(2026, 3, 2, 20, 30))
            reminders.reschedule()
            assertEquals(Instant.parse("2026-03-02T20:00:00Z"), nextAlarm())

            clock.setTo(LocalDateTime.of(2026, 3, 2, 22, 0))
            reminders.reschedule()
            assertEquals(Instant.parse("2026-03-03T19:00:00Z"), nextAlarm())
        }

    @Test
    fun alarm_showsTheRatingReminder_thenAimsAtTheTask() =
        runTest(dispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 2, 20, 4))
            reminders.onAlarm()
            assertEquals(listOf("Jeśli masz chwilę, możesz zapisać ocenę dnia."), shownTitles())
            assertEquals(Instant.parse("2026-03-02T20:00:00Z"), nextAlarm())

            clock.setTo(LocalDateTime.of(2026, 3, 2, 21, 2))
            reminders.onAlarm()
            // The rating reminder is not repeated; the task reminder is added.
            assertEquals(2, notifications.allNotifications.size)
            assertTrue(breathing.title in shownTitles())
        }

    @Test
    fun arousalTest_alarmShowsTheDueSurvey_andRecordsItsPrompt() =
        runTest(dispatcher) {
            val prompts = FakeArousalTestRepository()
            val first = planned.first()
            clock.setTo(first.at.plusSeconds(60))
            remindersWithArousalTest(prompts).onAlarm()
            assertEquals(listOf(first.id), prompts.randomPrompts)
            assertEquals(listOf("Zaznacz pobudzenie i nastrój. To zajmie kilka sekund."), shownTitles())
        }

    @Test
    fun arousalTest_aSurveyMoreThanAnHourLateIsSkipped() =
        runTest(dispatcher) {
            val prompts = FakeArousalTestRepository()
            clock.setTo(planned.first().at.plus(Duration.ofHours(2)))
            remindersWithArousalTest(prompts).onAlarm()
            assertTrue(planned.first().id !in prompts.randomPrompts)
        }

    /**
     * Two prompts of one day less than 55 minutes apart, so a late alarm finds both due (the planner keeps 45 minutes
     * between them). The first such day is found by search, so the test does not depend on one particular date.
     */
    private fun closeSurveyPair(): Pair<PlannedSurvey, PlannedSurvey> {
        val quiet = MomentPromptSettings.resolve(AppSettings(), TestData.config.momentDefaults)
        return (0L..365L)
            .asSequence()
            .flatMap { offset ->
                RandomSurveyPlanner
                    .plan(install.plusDays(offset), install, quiet, RandomSurveyPlanner.SEED)
                    .zipWithNext()
            }.first { (a, b) -> Duration.between(a.at, b.at) < Duration.ofMinutes(55) }
    }

    @Test
    fun arousalTest_twoSurveysDueAtOneAlarm_onlyTheLaterIsPromptedAndShown() =
        runTest(dispatcher) {
            val prompts = FakeArousalTestRepository()
            val (earlier, later) = closeSurveyPair()
            clock.setTo(later.at.plusSeconds(60))
            remindersWithArousalTest(prompts).onAlarm()
            // One survey notification has one id: the earlier prompt was never shown, so it gets no row.
            assertEquals(listOf(later.id), prompts.randomPrompts)
            assertNull(prompts.responses.value[earlier.id])
            assertEquals(1, shownTitles().count { it.startsWith("Zaznacz") })
        }

    @Test
    fun arousalTestOff_noSurveyIsShown() =
        runTest(dispatcher) {
            clock.setTo(planned.first().at.plusSeconds(60))
            reminders.onAlarm()
            assertTrue(arousal.randomPrompts.isEmpty())
            assertTrue(shownTitles().none { it.startsWith("Zaznacz") })
        }

    @Test
    fun ratedToday_noRatingReminder() =
        runTest(dispatcher) {
            ratings.save(Rating(monday, 4, setOf("calm")))
            clock.setTo(LocalDateTime.of(2026, 3, 2, 20, 4))
            reminders.onAlarm()
            assertTrue(notifications.allNotifications.isEmpty())
        }

    @Test
    fun veryLateAlarm_doesNotShowStaleReminders() =
        runTest(dispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 2, 23, 30))
            reminders.onAlarm()
            assertTrue(notifications.allNotifications.isEmpty())
        }

    @Test
    fun start_followsConsentAndTherapyStatus() =
        runTest(dispatcher) {
            settings.settingsFlow.value = AppSettings()
            reminders.start()
            assertNull(nextAlarm())

            settings.settingsFlow.value = AppSettings(consents = Consents(notifications = true))
            assertEquals(Instant.parse("2026-03-02T19:00:00Z"), nextAlarm())

            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            assertNull(nextAlarm())
        }

    @Test
    fun taskDoneInTheApp_removesItsNotification() =
        runTest(dispatcher) {
            notifier.showTaskReminder(breathing.id, breathing.title)
            reminders.start()
            tasks.complete(breathing.id, monday)
            assertTrue(notifications.allNotifications.isEmpty())
        }

    @Test
    fun erase_clearsAlarmAndNotifications() =
        runTest(dispatcher) {
            reminders.reschedule()
            notifier.showRatingReminder()
            reminders.erase()
            assertNull(nextAlarm())
            assertTrue(notifications.allNotifications.isEmpty())
        }

    @Test
    fun doneAction_marksTheTaskDoneForTodayOnce() =
        runTest(dispatcher) {
            val handler = CompletingTaskDoneHandler(tasks, config, clock)
            handler.markDone(breathing.id)
            handler.markDone(breathing.id)
            val completion = tasks.completionsFlow.value.single()
            assertEquals(breathing.id, completion.taskId)
            assertEquals(monday, completion.date)
        }

    @Test
    fun doneAction_ignoresUnknownTasks_andEndedTherapy() =
        runTest(dispatcher) {
            val handler = CompletingTaskDoneHandler(tasks, config, clock)
            handler.markDone("unknown")
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            handler.markDone(breathing.id)
            assertTrue(tasks.completionsFlow.value.isEmpty())
        }

    @Test
    fun doneAction_oneOffTaskDoneEarlier_isNotDoneAgain() =
        runTest(dispatcher) {
            val sayNo = TestData.tasks[1]
            tasks.completionsFlow.value = listOf(TaskCompletion("c", sayNo.id, monday.minusDays(1), null))
            CompletingTaskDoneHandler(tasks, config, clock).markDone(sayNo.id)
            assertEquals(1, tasks.completionsFlow.value.size)
        }
}
