package pl.thelpy.feature.calendar.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import pl.thelpy.feature.calendar.CalendarRoute as CalendarRouteScreen

/**
 * Kalendarz. Back pops the screen; [onRateToday] ("Oceń dzień" when today is unrated) starts the rating flow and is
 * wired in `:app`, like the top bar actions [onOpenHelp] and [onOpenProfile].
 */
public fun NavGraphBuilder.calendarGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onRateToday: () -> Unit,
) {
    composable<CalendarRoute> {
        CalendarRouteScreen(
            onBack = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
            onRateToday = onRateToday,
        )
    }
}

/** Kalendarz (D-097): daily ratings and therapy sessions of one month; opened from Dziś and from P14. */
@Serializable
public data object CalendarRoute
