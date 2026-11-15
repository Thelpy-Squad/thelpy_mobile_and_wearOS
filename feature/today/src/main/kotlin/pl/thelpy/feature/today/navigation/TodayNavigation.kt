package pl.thelpy.feature.today.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import pl.thelpy.feature.today.TodayRoute as TodayRouteScreen

/**
 * P10 (with the P20 snackbar and the P32 banner as states). Every exit leaves the feature, so all of them are
 * callbacks wired in `:app`: top bar ([onOpenHelp], [onOpenProfile]), widget cards ([onOpenRating], [onOpenMoments],
 * [onOpenTherapy], [onOpenNotes]), the calendar card ([onOpenCalendar], D-097) and the "Opisz" action of the P20
 * snackbar ([onDescribeMoment], P16).
 */
@Suppress("LongParameterList") // One callback per exit to another feature, wired in :app.
public fun NavGraphBuilder.todayGraph(
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRating: () -> Unit,
    onOpenMoments: () -> Unit,
    onOpenTherapy: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenCalendar: () -> Unit,
    onDescribeMoment: (momentId: String) -> Unit,
) {
    composable<TodayRoute> {
        TodayRouteScreen(
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
            onOpenRating = onOpenRating,
            onOpenMoments = onOpenMoments,
            onOpenTherapy = onOpenTherapy,
            onOpenNotes = onOpenNotes,
            onOpenCalendar = onOpenCalendar,
            onDescribeMoment = onDescribeMoment,
        )
    }
}

/** P10 Dziś: the start destination of the main graph and the first bottom tab. P20 and P32 are states of it. */
@Serializable
public data object TodayRoute
