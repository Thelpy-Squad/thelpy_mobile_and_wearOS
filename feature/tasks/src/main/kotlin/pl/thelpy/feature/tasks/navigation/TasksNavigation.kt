package pl.thelpy.feature.tasks.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import kotlinx.serialization.Serializable
import pl.thelpy.feature.tasks.task.TaskRoute as TaskDestination
import pl.thelpy.feature.tasks.therapy.TherapyRoute as TherapyDestination

/** P21 Terapia: bottom tab, shown when HOMEWORK is enabled (T-041). */
@Serializable
public data object TherapyRoute

/**
 * P22 Zadanie (T-041); deep link `thelpy://task/{taskId}` (task reminder, T-042). The ViewModel reads [taskId] from
 * the `SavedStateHandle` by this property name.
 */
@Serializable
public data class TaskRoute(
    val taskId: String,
)

/** Base of the task deep link; the full pattern is `thelpy://task/{taskId}`. */
public const val TASK_DEEP_LINK: String = "thelpy://task"

/** P21–P22. [onOpenSessionPreview] ("Co zobaczy terapeuta" → P27) is wired in `:app`. */
public fun NavGraphBuilder.tasksGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSessionPreview: () -> Unit,
) {
    composable<TherapyRoute> {
        TherapyDestination(
            onOpenTask = { taskId -> navController.navigate(TaskRoute(taskId)) },
            onOpenSessionPreview = onOpenSessionPreview,
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
        )
    }
    composable<TaskRoute>(
        deepLinks = listOf(navDeepLink<TaskRoute>(basePath = TASK_DEEP_LINK)),
    ) {
        TaskDestination(
            onBack = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
        )
    }
}
