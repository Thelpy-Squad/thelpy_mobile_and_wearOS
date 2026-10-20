package pl.thelpy.feature.tasks

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.testing.captureAllVariants
import pl.thelpy.core.testing.captureLight
import pl.thelpy.feature.tasks.task.TaskPreviewData
import pl.thelpy.feature.tasks.task.TaskScreen
import pl.thelpy.feature.tasks.task.TaskUiState
import pl.thelpy.feature.tasks.therapy.TherapyPreviewData
import pl.thelpy.feature.tasks.therapy.TherapyScreen

/** SPEC §5.2 P21 (3 states + waiting) and P22 (2 states): `src/test/screenshots/<screen>_<state>_<variant>.png`. */
@RunWith(AndroidJUnit4::class)
class TasksScreenshotTest {
    @Before
    fun disableAnimations() {
        Settings.Global.putFloat(
            ApplicationProvider.getApplicationContext<Application>().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @Test
    fun therapyInProgress() =
        captureAllVariants("therapy_in_progress") {
            ThelpyTheme { TherapyScreen(state = TherapyPreviewData.inProgress, onEvent = {}) }
        }

    @Test
    fun therapyAllDone() =
        captureLight(
            "therapy_all_done",
        ) { ThelpyTheme { TherapyScreen(state = TherapyPreviewData.allDone, onEvent = {}) } }

    @Test
    fun therapyNoTasks() =
        captureAllVariants(
            "therapy_no_tasks",
        ) { ThelpyTheme { TherapyScreen(state = TherapyPreviewData.empty, onEvent = {}) } }

    @Test
    fun therapyWaiting() =
        captureLight(
            "therapy_waiting",
        ) { ThelpyTheme { TherapyScreen(state = TherapyPreviewData.waiting, onEvent = {}) } }

    @Test
    fun taskTodo() =
        captureAllVariants("task_todo") {
            ThelpyTheme { TaskScreen(state = TaskPreviewData.todo, onEvent = {}) }
        }

    @Test
    fun taskDoneToday() =
        captureAllVariants(
            "task_done_today",
        ) { ThelpyTheme { TaskScreen(state = TaskPreviewData.doneToday, onEvent = {}) } }

    @Test
    fun taskNotFound() =
        captureLight("task_not_found") {
            ThelpyTheme { TaskScreen(state = TaskUiState.NotFound, onEvent = {}) }
        }
}
