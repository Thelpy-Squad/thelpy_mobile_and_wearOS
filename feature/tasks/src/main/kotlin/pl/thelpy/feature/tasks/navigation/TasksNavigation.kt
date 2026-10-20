package pl.thelpy.feature.tasks.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import pl.thelpy.feature.tasks.R

/** P21 Terapia: bottom tab, shown when HOMEWORK is enabled (T-041). */
@Serializable
public data object TherapyRoute

/** P22 Zadanie (T-041); deep link `thelpy://task/{taskId}` (task reminder, T-042). */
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
        PlaceholderScreen(
            title = stringResource(R.string.tasks_title_therapy),
            screenId = "P21",
            large = true,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
            actions = listOf(placeholderAction(R.string.tasks_action_session_preview, onOpenSessionPreview)),
        )
    }
    composable<TaskRoute>(
        deepLinks = listOf(navDeepLink<TaskRoute>(basePath = TASK_DEEP_LINK)),
    ) { entry ->
        PlaceholderScreen(
            title = stringResource(R.string.tasks_title_task),
            screenId = "P22 · ${entry.toRoute<TaskRoute>().taskId}",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
}
