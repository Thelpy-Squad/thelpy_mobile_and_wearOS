package pl.thelpy.core.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TaskKind
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate

/** "Due today" logic of every task kind (T-041). Monday 2026-03-02 … Sunday 2026-03-08. */
class TaskDayStatusTest {
    private val monday = LocalDate.of(2026, 3, 2)
    private val tuesday = monday.plusDays(1)
    private val thursday = monday.plusDays(3)
    private val friday = monday.plusDays(4)

    private fun recurring(
        days: Set<DayOfWeek>,
        active: Boolean = true,
    ) = HomeworkTask("r", "Spacer bez telefonu", "", TaskKind.RECURRING, days, null, null, active)

    private fun once(
        due: LocalDate?,
        active: Boolean = true,
    ) = HomeworkTask("o", "Zapisz sytuację", "", TaskKind.ONCE, emptySet(), due, null, active)

    private fun done(
        taskId: String,
        date: LocalDate,
    ) = TaskCompletion("c-$taskId-$date", taskId, date, null)

    @Nested
    inner class Recurring {
        private val daily = recurring(DayOfWeek.entries.toSet())
        private val monWedFri = recurring(setOf(MONDAY, WEDNESDAY, FRIDAY))

        @Test
        fun dailyIsDueEveryDay() {
            (0L..6L).forEach { offset ->
                assertEquals(TaskDayStatus.DUE, daily.statusOn(monday.plusDays(offset), emptyList()))
            }
        }

        @Test
        fun dueOnlyOnMatchingWeekdays() {
            assertEquals(TaskDayStatus.DUE, monWedFri.statusOn(monday, emptyList()))
            assertEquals(TaskDayStatus.NOT_DUE, monWedFri.statusOn(tuesday, emptyList()))
            assertEquals(TaskDayStatus.DUE, monWedFri.statusOn(friday, emptyList()))
        }

        @Test
        fun completionCountsForItsDayOnly() {
            val completions = listOf(done("r", monday))
            assertEquals(TaskDayStatus.DONE, monWedFri.statusOn(monday, completions))
            assertEquals(TaskDayStatus.NOT_DUE, monWedFri.statusOn(tuesday, completions))
            assertEquals(TaskDayStatus.DUE, monWedFri.statusOn(monday.plusDays(2), completions))
        }

        @Test
        fun doneOnAnUnscheduledDayIsDone() {
            assertEquals(TaskDayStatus.DONE, monWedFri.statusOn(tuesday, listOf(done("r", tuesday))))
        }

        @Test
        fun otherTasksCompletionsAreIgnored() {
            assertEquals(TaskDayStatus.DUE, monWedFri.statusOn(monday, listOf(done("other", monday))))
        }

        @Test
        fun inactiveIsNeverDue() {
            assertEquals(
                TaskDayStatus.NOT_DUE,
                recurring(DayOfWeek.entries.toSet(), active = false).statusOn(monday, emptyList()),
            )
        }
    }

    @Nested
    inner class Once {
        private val dueThursday = once(thursday)

        @Test
        fun dueEveryDayUpToAndIncludingTheDueDate() {
            assertEquals(TaskDayStatus.DUE, dueThursday.statusOn(monday, emptyList()))
            assertEquals(TaskDayStatus.DUE, dueThursday.statusOn(thursday, emptyList()))
        }

        @Test
        fun afterTheDueDateItWaits() {
            assertEquals(TaskDayStatus.WAITING, dueThursday.statusOn(friday, emptyList()))
        }

        @Test
        fun withoutDueDateItIsDueUntilDone() {
            assertEquals(TaskDayStatus.DUE, once(null).statusOn(friday.plusDays(30), emptyList()))
        }

        @Test
        fun doneOnTheCompletionDayThenDoneEarlier() {
            val completions = listOf(done("o", tuesday))
            assertEquals(TaskDayStatus.DUE, dueThursday.statusOn(monday, completions))
            assertEquals(TaskDayStatus.DONE, dueThursday.statusOn(tuesday, completions))
            assertEquals(TaskDayStatus.DONE_EARLIER, dueThursday.statusOn(thursday, completions))
            assertEquals(TaskDayStatus.DONE_EARLIER, dueThursday.statusOn(friday, completions))
        }

        @Test
        fun overdueCompletionIsDone() {
            assertEquals(TaskDayStatus.DONE, dueThursday.statusOn(friday, listOf(done("o", friday))))
        }

        @Test
        fun inactiveIsNotDue() {
            assertEquals(TaskDayStatus.NOT_DUE, once(thursday, active = false).statusOn(friday, emptyList()))
        }
    }

    @Test
    fun countsForDay() {
        assertTrue(TaskDayStatus.DUE.countsForDay)
        assertTrue(TaskDayStatus.DONE.countsForDay)
        assertTrue(TaskDayStatus.WAITING.countsForDay)
        assertFalse(TaskDayStatus.DONE_EARLIER.countsForDay)
        assertFalse(TaskDayStatus.NOT_DUE.countsForDay)
    }
}
