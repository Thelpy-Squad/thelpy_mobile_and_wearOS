package pl.thelpy.feature.today.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import pl.thelpy.feature.today.R

/**
 * P10 (with the P20 snackbar and the P32 banner as states). Every exit leaves the feature, so all of them are
 * callbacks wired in `:app`: top bar ([onOpenHelp], [onOpenProfile]), widget cards ([onOpenRating], [onOpenMoments],
 * [onOpenTherapy], [onOpenNotes]). Screen tasks add a callback per new exit.
 */
@Suppress("LongParameterList") // One callback per exit to another feature, wired in :app.
public fun NavGraphBuilder.todayGraph(
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRating: () -> Unit,
    onOpenMoments: () -> Unit,
    onOpenTherapy: () -> Unit,
    onOpenNotes: () -> Unit,
) {
    composable<TodayRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.today_title),
            screenId = "P10",
            large = true,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
            actions =
                listOf(
                    placeholderAction(R.string.today_action_rating, onOpenRating),
                    placeholderAction(R.string.today_action_moments, onOpenMoments),
                    placeholderAction(R.string.today_action_therapy, onOpenTherapy),
                    placeholderAction(R.string.today_action_notes, onOpenNotes),
                ),
        )
    }
}

/** P10 Dziś: the start destination of the main graph and the first bottom tab. P20 and P32 are states of it. */
@Serializable
public data object TodayRoute
