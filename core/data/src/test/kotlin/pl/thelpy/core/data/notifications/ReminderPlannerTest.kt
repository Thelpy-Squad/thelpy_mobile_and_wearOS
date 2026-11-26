package pl.thelpy.core.data.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Which reminders exist on a day (Monday 2026-03-02, CET = UTC+1). */
class ReminderPlannerTest {
    private val monday = LocalDate.of(2026, 3, 2)
    private val breathing = TestData.tasks[0] // daily, reminder 21:00
    private val sayNo = TestData.tasks[1] // one-off due Thursday, no reminder
    private val consented = AppSettings(consents = Consents(notifications = true))
    private val inputs = ReminderInputs(consented, TestData.config, TestData.tasks, emptyList())

    @Test
    fun ratingAt20_andTaskAtItsReminderTime_sorted() {
        assertEquals(
            listOf(
                PlannedReminder.Rating(Instant.parse("2026-03-02T19:00:00Z")),
                PlannedReminder.Task(Instant.parse("2026-03-02T20:00:00Z"), breathing.id, breathing.title),
            ),
            planReminders(inputs, listOf(monday)),
        )
    }

    @Test
    fun ratingTimeComesFromSettings_andCanBeTurnedOff() {
        val at1930 = inputs.copy(settings = consented.copy(ratingReminderTime = LocalTime.of(19, 30)))
        assertEquals(
            Instant.parse("2026-03-02T18:30:00Z"),
            planReminders(at1930, listOf(monday)).filterIsInstance<PlannedReminder.Rating>().single().at,
        )
        val off = inputs.copy(settings = consented.copy(ratingReminderEnabled = false))
        assertTrue(planReminders(off, listOf(monday)).none { it is PlannedReminder.Rating })
    }

    @Test
    fun taskDoneToday_isNotReminded_butTomorrowIs() {
        val done = inputs.copy(completions = listOf(TaskCompletion("c", breathing.id, monday, null)))
        val plan = planReminders(done, listOf(monday, monday.plusDays(1)))
        assertEquals(
            listOf(Instant.parse("2026-03-03T20:00:00Z")),
            plan.filterIsInstance<PlannedReminder.Task>().map { it.at },
        )
    }

    @Test
    fun oneOffTask_remindedUntilItsDueDate_notWhenOverdue() {
        val withReminder = sayNo.copy(reminderTime = LocalTime.of(18, 0))
        val plan = { date: LocalDate -> planReminders(inputs.copy(tasks = listOf(withReminder)), listOf(date)) }
        assertEquals(1, plan(LocalDate.of(2026, 3, 5)).filterIsInstance<PlannedReminder.Task>().size)
        assertTrue(plan(LocalDate.of(2026, 3, 6)).none { it is PlannedReminder.Task })
    }

    @Test
    fun recurringTask_onlyOnItsDays() {
        val tuesdays = breathing.copy(daysOfWeek = setOf(java.time.DayOfWeek.TUESDAY))
        val plan = planReminders(inputs.copy(tasks = listOf(tuesdays)), listOf(monday, monday.plusDays(1)))
        assertEquals(
            listOf(Instant.parse("2026-03-03T20:00:00Z")),
            plan.filterIsInstance<PlannedReminder.Task>().map { it.at },
        )
    }

    @Test
    fun nothingWithoutConsent_config_orAfterTherapyEnded() {
        assertTrue(planReminders(inputs.copy(settings = AppSettings()), listOf(monday)).isEmpty())
        assertTrue(planReminders(inputs.copy(config = null), listOf(monday)).isEmpty())
        val ended = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
        assertTrue(planReminders(inputs.copy(config = ended), listOf(monday)).isEmpty())
    }

    @Test
    fun disabledWidgets_haveNoReminders() {
        val onlyRating = TestData.config.copy(widgets = setOf(WidgetType.WELLBEING_RATING))
        assertTrue(planReminders(inputs.copy(config = onlyRating), listOf(monday)).all { it is PlannedReminder.Rating })
        val onlyHomework = TestData.config.copy(widgets = setOf(WidgetType.HOMEWORK))
        assertTrue(planReminders(inputs.copy(config = onlyHomework), listOf(monday)).all { it is PlannedReminder.Task })
    }

    @Test
    fun randomSurveys_plannedOnlyWithTheArousalTestAndAnInstallDate() {
        val install = monday.minusDays(30)
        val on = inputs.copy(arousalTestEnabled = true, installDate = install)
        val surveys = planReminders(on, listOf(monday)).filterIsInstance<PlannedReminder.RandomSurvey>()
        assertEquals(listOf("random-2026-03-02-0", "random-2026-03-02-1", "random-2026-03-02-2"), surveys.map { it.id })

        assertTrue(
            planReminders(inputs.copy(installDate = install), listOf(monday)).none {
                it is PlannedReminder.RandomSurvey
            },
        )
        assertTrue(
            planReminders(inputs.copy(arousalTestEnabled = true), listOf(monday)).none {
                it is PlannedReminder.RandomSurvey
            },
        )
        assertTrue(planReminders(on.copy(settings = AppSettings()), listOf(monday)).isEmpty())
        assertTrue(planReminders(on.copy(config = null), listOf(monday)).isEmpty())
    }

    @Test
    fun randomSurveys_keepTheRatingAndTaskRemindersAsTheyWere() {
        val on = inputs.copy(arousalTestEnabled = true, installDate = monday.minusDays(30))
        val withoutTest = planReminders(inputs, listOf(monday)).toSet()
        assertEquals(
            withoutTest,
            planReminders(on, listOf(monday)).filter { it !is PlannedReminder.RandomSurvey }.toSet(),
        )
    }
}
