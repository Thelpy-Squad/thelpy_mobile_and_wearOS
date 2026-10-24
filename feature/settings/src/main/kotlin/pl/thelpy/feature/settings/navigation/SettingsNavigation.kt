package pl.thelpy.feature.settings.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import pl.thelpy.feature.settings.datasent.DataSentRoute as DataSentScreenRoute
import pl.thelpy.feature.settings.delete.DeleteDataRoute as DeleteDataScreenRoute
import pl.thelpy.feature.settings.profile.ProfileRoute as ProfileScreenRoute

/** P29 Profil i prywatność: opened by the profile icon of every top bar (T-073). P32 is a state of P10, not a route. */
@Serializable
public data object ProfileRoute

/** P30 Co jest wysyłane (T-073); also opened from onboarding P07. */
@Serializable
public data object DataSentRoute

/**
 * P31 Usuń wszystkie dane (T-073), a full-screen step. After deletion the session becomes signed out and `:app`
 * returns to onboarding by itself; the screen does not navigate.
 */
@Serializable
public data object DeleteDataRoute

/**
 * P29–P31. Exits that leave the feature: Help ([onOpenHelp]), the moment settings P19 ([onOpenMomentSettings]) and
 * watch pairing P06 outside the onboarding ([onPairWatch], D-083).
 */
public fun NavGraphBuilder.settingsGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenMomentSettings: () -> Unit,
    onPairWatch: () -> Unit,
) {
    composable<ProfileRoute> {
        ProfileScreenRoute(
            onBack = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onOpenMomentSettings = onOpenMomentSettings,
            onPairWatch = onPairWatch,
            onOpenDataInfo = { navController.navigate(DataSentRoute) { launchSingleTop = true } },
            onOpenDelete = { navController.navigate(DeleteDataRoute) { launchSingleTop = true } },
        )
    }
    composable<DataSentRoute> {
        DataSentScreenRoute(onBack = { navController.popBackStack() }, onOpenHelp = onOpenHelp)
    }
    composable<DeleteDataRoute> {
        DeleteDataScreenRoute(onBack = { navController.popBackStack() }, onOpenHelp = onOpenHelp)
    }
}
