package pl.thelpy.feature.moments.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import pl.thelpy.feature.moments.R

/** P17 Momenty — temporary standalone route (T-035b) until T-050 moves the list into the Notes tab. */
@Serializable
public data object MomentsRoute

/**
 * P16 Opis momentu (sheet in the design); deep link `thelpy://moment/{momentId}` (moment notification, T-063).
 * The screen task may turn the destination into a `dialog<…>` or bottom-sheet destination; the route stays.
 */
@Serializable
public data class MomentDescribeRoute(
    val momentId: String,
)

/** P18 Szczegóły momentu (T-064). */
@Serializable
public data class MomentDetailRoute(
    val momentId: String,
)

/** P19 Ustawienia momentów (T-064). */
@Serializable
public data object MomentSettingsRoute

/** Base of the moment deep link; the full pattern is `thelpy://moment/{momentId}`. */
public const val MOMENT_DEEP_LINK: String = "thelpy://moment"

/** P16–P19. All exits stay inside the feature except the top bar ([onOpenHelp], [onOpenProfile]). */
public fun NavGraphBuilder.momentsGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    composable<MomentsRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.moments_title_list),
            screenId = "P17",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
            actions =
                listOf(
                    placeholderAction(R.string.moments_action_settings) { navController.navigate(MomentSettingsRoute) },
                ),
        )
    }
    composable<MomentDescribeRoute>(
        deepLinks = listOf(navDeepLink<MomentDescribeRoute>(basePath = MOMENT_DEEP_LINK)),
    ) { entry ->
        val route = entry.toRoute<MomentDescribeRoute>()
        PlaceholderScreen(
            title = stringResource(R.string.moments_title_describe),
            screenId = "P16 · ${route.momentId}",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
            actions =
                listOf(
                    placeholderAction(R.string.moments_action_details) {
                        navController.navigate(MomentDetailRoute(route.momentId))
                    },
                ),
        )
    }
    composable<MomentDetailRoute> { entry ->
        PlaceholderScreen(
            title = stringResource(R.string.moments_title_detail),
            screenId = "P18 · ${entry.toRoute<MomentDetailRoute>().momentId}",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
    composable<MomentSettingsRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.moments_title_settings),
            screenId = "P19",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
}
