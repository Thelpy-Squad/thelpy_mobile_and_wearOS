package pl.thelpy.feature.tasks.task

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeTaskRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.tasks.common.TaskRecurrence
import java.time.Duration
import java.time.LocalDate

/** P22 on Wednesday 2026-03-04 (Warsaw). */
class TaskViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val monday = LocalDate.of(2026, 3, 2)
    private val wednesday = monday.plusDays(2)
    private val clock = TestClock().apply { advanceBy(Duration.ofDays(2)) }
    private val breathing = TestData.tasks[0]
    private val sayNo = TestData.tasks[1]
    private val config = FakeConfigRepository(TestData.config)
    private val tasks = FakeTaskRepository(TestData.tasks)

    private fun viewModel(id: String? = breathing.id) =
        TaskViewModel(
            savedStateHandle = SavedStateHandle(if (id == null) emptyMap() else mapOf(TaskViewModel.TASK_ID_KEY to id)),
            configRepository = config,
            taskRepository = tasks,
            clock = clock,
        )

    private suspend fun ReceiveTurbine<TaskUiState>.awaitLoaded(): TaskUiState {
        var state = awaitItem()
        while (state == TaskUiState.Loading) state = awaitItem()
        return state
    }

    @Test
    fun todo_showsTheTaskAndThisWeek() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.completionsFlow.value =
                listOf(
                    TaskCompletion("c0", breathing.id, monday, null),
                    TaskCompletion("c-last-week", breathing.id, monday.minusDays(1), null),
                )
            viewModel().uiState.test {
                val content = awaitLoaded() as TaskUiState.Content
                assertEquals("Oddech 4-7-8", content.title)
                assertEquals("Wieczorem, przed snem, 3 rundy.", content.description)
                assertEquals(TaskRecurrence.Daily, content.recurrence)
                assertNull(content.done)
                assertTrue(content.canComplete)
                assertEquals((0L..6L).map { monday.plusDays(it) }, content.week.map { it.date })
                assertEquals(
                    listOf(WeekDayStatus.Done) + List(6) { WeekDayStatus.Planned },
                    content.week.map { it.status },
                )
                assertEquals(listOf(wednesday), content.week.filter { it.isToday }.map { it.date })
            }
        }

    @Test
    fun markDone_withNote_recordsTodaysCompletion_andShowsDoneToday() =
        runTest(mainDispatcherRule.testDispatcher) {
            val vm = viewModel()
            vm.uiState.test {
                awaitLoaded()
                vm.onEvent(TaskEvent.NoteChanged("  Druga runda była spokojniejsza. "))
                awaitItem()
                vm.onEvent(TaskEvent.MarkDone)
                var content = awaitItem() as TaskUiState.Content
                while (content.done == null || content.saving) content = awaitItem() as TaskUiState.Content
                assertEquals(
                    TaskDone(wednesday, today = true, note = "  Druga runda była spokojniejsza. "),
                    content.done,
                )
                assertFalse(content.canComplete)
                assertEquals(WeekDayStatus.Done, content.week[2].status)
                cancelAndIgnoreRemainingEvents()
            }
            val completion = tasks.completionsFlow.value.single()
            assertEquals(wednesday, completion.date)
            assertEquals(breathing.id, completion.taskId)
        }

    @Test
    fun noteIsLimited() =
        runTest(mainDispatcherRule.testDispatcher) {
            val vm = viewModel()
            vm.uiState.test {
                awaitLoaded()
                vm.onEvent(TaskEvent.NoteChanged("a".repeat(TaskViewModel.NOTE_LIMIT + 20)))
                assertEquals(TaskViewModel.NOTE_LIMIT, (awaitItem() as TaskUiState.Content).note.length)
            }
        }

    @Test
    fun recurringDoneToday_isDoneToday_andCannotBeDoneAgain() =
        runTest(mainDispatcherRule.testDispatcher) {
            tasks.completionsFlow.value = listOf(TaskCompletion("c1", breathing.id, wednesday, null))
            val vm = viewModel()
            vm.uiState.test {
                val content = awaitLoaded() as TaskUiState.Content
                assertEquals(TaskDone(wednesday, today = true, note = null), content.done)
                vm.onEvent(TaskEvent.MarkDone)
                expectNoEvents()
            }
            assertEquals(1, tasks.completionsFlow.value.size)
        }

    @Test
    fun oneOffTask_showsItsDueDate_andAnEarlierCompletion() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel(sayNo.id).uiState.test {
                val todo = awaitLoaded() as TaskUiState.Content
                assertEquals(TaskRecurrence.Once(LocalDate.of(2026, 3, 5), overdue = false), todo.recurrence)
                assertEquals(
                    listOf(LocalDate.of(2026, 3, 5)),
                    todo.week.filter { it.status == WeekDayStatus.Planned }.map { it.date },
                )
                tasks.completionsFlow.value = listOf(TaskCompletion("c1", sayNo.id, monday, null))
                val done = awaitItem() as TaskUiState.Content
                assertEquals(TaskDone(monday, today = false, note = null), done.done)
            }
        }

    @Test
    fun unknownOrMissingTask_isNotFound() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel("nope").uiState.test { assertEquals(TaskUiState.NotFound, awaitLoaded()) }
            viewModel(null).uiState.test { assertEquals(TaskUiState.NotFound, awaitLoaded()) }
        }

    @Test
    fun taskRemovedOnRefresh_becomesNotFound() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test {
                awaitLoaded()
                tasks.tasksFlow.value = listOf(sayNo)
                assertEquals(TaskUiState.NotFound, awaitItem())
            }
        }

    @Test
    fun therapyEnded_isReadOnly() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            val vm = viewModel()
            vm.uiState.test {
                val content = awaitLoaded() as TaskUiState.Content
                assertTrue(content.readOnly)
                assertFalse(content.canComplete)
                vm.onEvent(TaskEvent.MarkDone)
                expectNoEvents()
            }
            assertTrue(tasks.completionsFlow.value.isEmpty())
        }
}
