package pl.thelpy.feature.rating.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.navDeepLink
import kotlinx.serialization.Serializable
import pl.thelpy.feature.rating.FaceRoute
import pl.thelpy.feature.rating.FeelingsRoute
import pl.thelpy.feature.rating.RatingViewModel
import pl.thelpy.feature.rating.SavedRoute
import pl.thelpy.feature.rating.history.HistoryRoute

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
 * P11–P14. [onFinished] ("Wróć do Dziś" on P13) is wired in `:app` and pops the whole flow back to Dziś;
 * [onOpenCalendar] ("Zobacz kalendarz" on P14) opens the calendar of `:feature:calendar` (D-097).
 */
public fun NavGraphBuilder.ratingGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onFinished: () -> Unit,
    onOpenCalendar: () -> Unit,
) {
    navigation<RatingGraph>(startDestination = RatingFeelingsRoute) {
        composable<RatingFeelingsRoute>(
            deepLinks = listOf(navDeepLink<RatingFeelingsRoute>(basePath = RATING_DEEP_LINK)),
        ) { entry ->
            FeelingsRoute(
                viewModel = ratingFlowViewModel(navController, entry),
                onNext = { navController.navigate(RatingFaceRoute) },
                onBack = { navController.popBackStack() },
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
            )
        }
        composable<RatingFaceRoute> { entry ->
            FaceRoute(
                viewModel = ratingFlowViewModel(navController, entry),
                onSaveSuccess = { navController.navigate(RatingSavedRoute) { launchSingleTop = true } },
                onBack = { navController.popBackStack() },
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
            )
        }
        composable<RatingSavedRoute> { entry ->
            SavedRoute(
                viewModel = ratingFlowViewModel(navController, entry),
                onBackToToday = onFinished,
                onOpenHistory = { navController.navigate(RatingHistoryRoute) },
                onHelp = onOpenHelp,
                onProfile = onOpenProfile,
            )
        }
    }
    composable<RatingHistoryRoute> {
        HistoryRoute(
            onBack = { navController.popBackStack() },
            onOpenCalendar = onOpenCalendar,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
}

/** The flow's ViewModel, shared by P11–P13 through the [RatingGraph] entry. */
@Composable
private fun ratingFlowViewModel(
    navController: NavController,
    entry: NavBackStackEntry,
): RatingViewModel {
    val graphEntry = remember(entry) { navController.getBackStackEntry<RatingGraph>() }
    return hiltViewModel(graphEntry)
}
