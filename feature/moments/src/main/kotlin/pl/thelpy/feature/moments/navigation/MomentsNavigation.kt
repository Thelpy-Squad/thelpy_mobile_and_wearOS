package pl.thelpy.feature.moments.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import kotlinx.serialization.Serializable
import pl.thelpy.feature.moments.describe.DescribeMomentRoute
import pl.thelpy.feature.moments.detail.MomentDetailRoute
import pl.thelpy.feature.moments.list.MomentListRoute
import pl.thelpy.feature.moments.settings.MomentSettingsRoute

/** P17 Momenty — temporary standalone route (T-035b) until T-050 moves the list into the Notes tab. */
@Serializable
public data object MomentsRoute

/**
 * P16 Opis momentu (sheet in the design); deep link `thelpy://moment/{momentId}` (moment notification, T-063).
 * A full-screen destination rather than a sheet: it is also the deep-link target, so it has its own top bar (Help).
 * The ViewModel reads [momentId] from the `SavedStateHandle` by this property name.
 */
@Serializable
public data class MomentDescribeRoute(
    val momentId: String,
)

/** P18 Szczegóły momentu; the ViewModel reads [momentId] from the `SavedStateHandle` by this property name. */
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
        MomentListRoute(
            onBack = { navController.popBackStack() },
            onDescribe = { id -> navController.navigate(MomentDescribeRoute(id)) },
            onOpenDetail = { id -> navController.navigate(MomentDetailRoute(id)) },
            onOpenSettings = { navController.navigate(MomentSettingsRoute) },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
        )
    }
    composable<MomentDescribeRoute>(
        deepLinks = listOf(navDeepLink<MomentDescribeRoute>(basePath = MOMENT_DEEP_LINK)),
    ) {
        DescribeMomentRoute(
            onClose = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
        )
    }
    composable<MomentDetailRoute> {
        MomentDetailRoute(
            onEdit = { id -> navController.navigate(MomentDescribeRoute(id)) },
            onClose = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
        )
    }
    composable<MomentSettingsRoute> {
        MomentSettingsRoute(
            onBack = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
        )
    }
}
