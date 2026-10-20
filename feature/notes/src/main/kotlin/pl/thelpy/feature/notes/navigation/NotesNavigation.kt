package pl.thelpy.feature.notes.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import pl.thelpy.feature.notes.R

/** P24 Notes: bottom tab, shown when NOTES or MOMENTS is enabled (T-050). P25 is a sheet shown by this screen. */
@Serializable
public data object NotesRoute

/** P26 Archiwum — list of past cycles (T-053). */
@Serializable
public data object ArchiveRoute

/** P26 — one archived cycle, read-only (T-053). */
@Serializable
public data class ArchivedCycleRoute(
    val cycleId: String,
)

/** P27 Co zobaczy terapeuta (T-053); also opened from P21. */
@Serializable
public data object SessionPreviewRoute

/** P24–P27. All exits stay inside the feature except the top bar ([onOpenHelp], [onOpenProfile]). */
public fun NavGraphBuilder.notesGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    composable<NotesRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.notes_title_notes),
            screenId = "P24",
            large = true,
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
            actions =
                listOf(
                    placeholderAction(R.string.notes_action_archive) { navController.navigate(ArchiveRoute) },
                    placeholderAction(R.string.notes_action_session_preview) {
                        navController.navigate(SessionPreviewRoute)
                    },
                ),
        )
    }
    composable<ArchiveRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.notes_title_archive),
            screenId = "P26",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
    composable<ArchivedCycleRoute> { entry ->
        PlaceholderScreen(
            title = stringResource(R.string.notes_title_archive),
            screenId = "P26 · ${entry.toRoute<ArchivedCycleRoute>().cycleId}",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
    composable<SessionPreviewRoute> {
        PlaceholderScreen(
            title = stringResource(R.string.notes_title_session_preview),
            screenId = "P27",
            onBack = { navController.popBackStack() },
            onHelp = onOpenHelp,
            onProfile = onOpenProfile,
        )
    }
}
