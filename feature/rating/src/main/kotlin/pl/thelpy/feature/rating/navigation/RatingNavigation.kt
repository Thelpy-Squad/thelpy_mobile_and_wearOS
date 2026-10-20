package pl.thelpy.feature.rating.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.navDeepLink
import kotlinx.serialization.Serializable
import pl.thelpy.feature.rating.R

/**
 * Nested graph of the rating flow P11 → P12 → P13. Navigate here (not to [RatingFeelingsRoute]) to start the flow;
 * screens of the flow may share a ViewModel scoped to `navController.getBackStackEntry<RatingGraph>()`.
 */
@Serializable
public data object RatingGraph

/** P11 Ocena — uczucia; deep link `thelpy://rating` (rating reminder). */
@Serializable
public data object RatingFeelingsRoute

/** P12 Ocena — buźka. */
@Serializable
public data object RatingFaceRoute

/** P13 Zapisano. */
@Serializable
public data object RatingSavedRoute

/** P14 Historia samopoczucia (T-044); outside [RatingGraph]. */
@Serializable
public data object RatingHistoryRoute

public const val RATING_DEEP_LINK: String = "thelpy://rating"

/**
 * P11–P14. [onFinished] ("Wróć do Dziś" on P13) is wired in `:app` and pops the whole flow back to Dziś.
 */
public fun NavGraphBuilder.ratingGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onFinished: () -> Unit,
) {
    navigation<RatingGraph>(startDestination = RatingFeelingsRoute) {
        composable<RatingFeelingsRoute>(
            deepLinks = listOf(navDeepLink<RatingFeelingsRoute>(basePath = RATING_DEEP_LINK)),
        ) {
            PlaceholderScreen(
                title = stringResource(R.string.rating_title_feelings),
                screenId = "P11",
                onBack = { navController.popBackStack() },
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
                actions =
                    listOf(placeholderAction(R.string.rating_action_next) { navController.navigate(RatingFaceRoute) }),
            )
        }
        composable<RatingFaceRoute> {
            PlaceholderScreen(
                title = stringResource(R.string.rating_title_face),
                screenId = "P12",
                onBack = { navController.popBackStack() },
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
                actions =
                    listOf(placeholderAction(R.string.rating_action_save) { navController.navigate(RatingSavedRoute) }),
            )
        }
        composable<RatingSavedRoute> {
            PlaceholderScreen(
                title = stringResource(R.string.rating_title_saved),
                screenId = "P13",
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
                actions =
                    listOf(
                        placeholderAction(R.string.rating_action_history) {
                            navController.navigate(RatingHistoryRoute)
                        },
                        placeholderAction(R.string.rating_action_back_to_today, onFinished),
                    ),
            )
        }
    }
    composable<RatingHistoryRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.rating_title_history),
            screenId = "P14",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
}
