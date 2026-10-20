package pl.thelpy.feature.settings.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import pl.thelpy.feature.settings.R

/** P29 Profil i prywatność: opened by the profile icon of every top bar (T-073). P32 is a state of P10, not a route. */
@Serializable
public data object ProfileRoute

/** P30 Co jest wysyłane (T-073); also opened from onboarding P07. */
@Serializable
public data object DataSentRoute

/**
 * P31 Usuń wszystkie dane (dialog in the design, T-073; may become a `dialog<…>` destination). After deletion the
 * session becomes signed out and `:app` returns to onboarding by itself; the screen does not navigate.
 */
@Serializable
public data object DeleteDataRoute

/** P29–P31. Only the help action leaves the feature ([onOpenHelp]). */
public fun NavGraphBuilder.settingsGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
) {
    composable<ProfileRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.settings_title_profile),
            screenId = "P29",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            actions =
                listOf(
                    placeholderAction(R.string.settings_action_data_sent) { navController.navigate(DataSentRoute) },
                    placeholderAction(R.string.settings_action_delete) { navController.navigate(DeleteDataRoute) },
                ),
        )
    }
    composable<DataSentRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.settings_title_data_sent),
            screenId = "P30",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = { navController.navigate(ProfileRoute) { launchSingleTop = true } },
        )
    }
    composable<DeleteDataRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.settings_title_delete),
            screenId = "P31",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = { navController.popBackStack(ProfileRoute, inclusive = false) },
        )
    }
}
