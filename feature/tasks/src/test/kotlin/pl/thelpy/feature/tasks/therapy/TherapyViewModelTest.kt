package pl.thelpy.feature.tasks.therapy

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TaskKind
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeTaskRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.tasks.common.TaskProgress
import pl.thelpy.feature.tasks.common.TaskRecurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** P21 on Monday 2026-03-02 09:00 Warsaw (TestClock default); next session Thursday 2026-03-05 17:00. */
class TherapyViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()
    private val monday = LocalDate.of(2026, 3, 2)
    private val breathing = TestData.tasks[0]
    private val sayNo = TestData.tasks[1]
    private val walkTueThu =
        HomeworkTask(
            "walk",
            "Spacer bez telefonu",
            "",
            TaskKind.RECURRING,
            setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY),
            null,
            null,
            true,
        )
    private val config = FakeConfigRepository(TestData.config)
    private val tasks = FakeTaskRepository(listOf(walkTueThu, breathing, sayNo))

    private fun viewModel() = TherapyViewModel(config, tasks, clock)

    private suspend fun ReceiveTurbine<TherapyUiState>.awaitLoaded(): TherapyUiState {
        var state = awaitItem()
        while (state == TherapyUiState.Loading) state = awaitItem()
        return state
    }

    @Test
    fun todaysTasksComeFirst_withRecurrenceAndProgress() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test {
                val content = awaitLoaded() as TherapyUiState.Content
                assertEquals(listOf(breathing.id, sayNo.id, walkTueThu.id), content.tasks.map { it.id })
                assertEquals(TaskRecurrence.Daily, content.tasks[0].recurrence)
                assertEquals(LocalTime.of(21, 0), content.tasks[0].reminderTime)
                assertEquals(
                    TaskRecurrence.Once(LocalDate.of(2026, 3, 5), overdue = false),
                    content.tasks[1].recurrence,
                )
                assertEquals(
                    TaskRecurrence.Weekly(listOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)),
                    content.tasks[2].recurrence,
                )
                assertTrue(content.tasks.all { it.progress == TaskProgress.Todo })
                assertEquals(2, content.dueToday)
                assertEquals(0, content.doneToday)
                assertFalse(content.allDoneToday)
                assertFalse(content.readOnly)
            }
        }

    @Test
    fun sessionCard_showsTheNextSession() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test {
                val session = (awaitLoaded() as TherapyUiState.Content).session
                assertEquals(
                    TherapySession(LocalDate.of(2026, 3, 5), LocalTime.of(17, 0), 3, false, "Marta Wiśniewska"),
                    session,
                )
            }
        }

    @Test
    fun toggling_recordsACompletionForToday_andMarksItDone() =
        runTest(mainDispatcherRule.testDispatcher) {
            val vm = viewModel()
            vm.uiState.test {
                awaitLoaded()
                vm.onEvent(TherapyEvent.ToggleTask(breathing.id))
                val content = awaitItem() as TherapyUiState.Content
                assertEquals(TaskProgress.Done, content.tasks.first { it.id == breathing.id }.progress)
                assertEquals(1, content.doneToday)
                val completion = tasks.completionsFlow.value.single()
                assertEquals(breathing.id, completion.taskId)
                assertEquals(monday, completion.date)
                assertNull(completion.note)
            }
        }

    @Test
    fun togglingADoneTask_doesNothing() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.completionsFlow.value = listOf(TaskCompletion("c1", breathing.id, monday, null))
            val vm = viewModel()
            vm.uiState.test {
                awaitLoaded()
                vm.onEvent(TherapyEvent.ToggleTask(breathing.id))
                expectNoEvents()
            }
            assertEquals(1, tasks.completionsFlow.value.size)
        }

    @Test
    fun allTodaysTasksDone_isAllDone() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.completionsFlow.value =
                listOf(TaskCompletion("c1", breathing.id, monday, null), TaskCompletion("c2", sayNo.id, monday, "ok"))
            viewModel().uiState.test {
                val content = awaitLoaded() as TherapyUiState.Content
                assertTrue(content.allDoneToday)
                assertEquals(
                    listOf(TaskProgress.Done, TaskProgress.Done, TaskProgress.Todo),
                    content.tasks.map { it.progress },
                )
            }
        }

    @Test
    fun overdueOneOffTask_waits() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.tasksFlow.value = listOf(sayNo.copy(dueDate = LocalDate.of(2026, 2, 26)))
            viewModel().uiState.test {
                val task = (awaitLoaded() as TherapyUiState.Content).tasks.single()
                assertEquals(TaskProgress.Waiting, task.progress)
                assertEquals(TaskRecurrence.Once(LocalDate.of(2026, 2, 26), overdue = true), task.recurrence)
            }
        }

    @Test
    fun oneOffTaskDoneOnAnEarlierDay_isDone_andNotCountedToday() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.completionsFlow.value = listOf(TaskCompletion("c1", sayNo.id, monday.minusDays(2), null))
            viewModel().uiState.test {
                val content = awaitLoaded() as TherapyUiState.Content
                assertEquals(TaskProgress.Done, content.tasks.first { it.id == sayNo.id }.progress)
                assertEquals(1, content.dueToday)
            }
        }

    @Test
    fun noTasks_isEmpty_withTheSessionCard() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.tasksFlow.value = emptyList()
            viewModel().uiState.test {
                val empty = awaitLoaded() as TherapyUiState.Empty
                assertEquals(LocalDate.of(2026, 3, 5), empty.session?.date)
            }
        }

    @Test
    fun opening_refreshesTheTaskList() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.remoteTasks = listOf(breathing)
            viewModel().uiState.test {
                assertEquals(listOf(breathing.id), (awaitLoaded() as TherapyUiState.Content).tasks.map { it.id })
            }
        }

    @Test
    fun failedRefresh_keepsTheCachedList() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.refreshFailure = AppError.Network()
            viewModel().uiState.test {
                assertEquals(3, (awaitLoaded() as TherapyUiState.Content).tasks.size)
            }
        }

    @Test
    fun therapyEnded_isReadOnly_withoutSession_andTogglingDoesNothing() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            val vm = viewModel()
            vm.uiState.test {
                val content = awaitLoaded() as TherapyUiState.Content
                assertTrue(content.readOnly)
                assertNull(content.session)
                vm.onEvent(TherapyEvent.ToggleTask(breathing.id))
                expectNoEvents()
            }
            assertTrue(tasks.completionsFlow.value.isEmpty())
        }
}
