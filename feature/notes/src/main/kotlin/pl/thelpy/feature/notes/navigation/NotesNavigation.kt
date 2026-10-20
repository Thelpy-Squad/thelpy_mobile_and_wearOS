package pl.thelpy.feature.notes.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import pl.thelpy.feature.notes.NotesTab
import pl.thelpy.feature.notes.R
import pl.thelpy.feature.notes.NotesRoute as NotesRouteScreen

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

/**
 * Selects a sub-tab of P24 when [NotesRoute] is the current destination, e.g. right after switching to the Notes tab
 * from the Dziś moments card. A tab that the config hides falls back to the first visible one.
 */
public fun NavController.showNotesTab(tab: NotesTab) {
    val entry = currentBackStackEntry?.takeIf { it.destination.hasRoute<NotesRoute>() }
    entry?.savedStateHandle?.set(REQUESTED_TAB_KEY, tab.name)
}

/** Key in the [NotesRoute] entry's own `SavedStateHandle` (not the ViewModel's) for [showNotesTab]. */
private const val REQUESTED_TAB_KEY = "notes_requested_tab"

/**
 * P24–P27. All exits stay inside the feature except the top bar ([onOpenHelp], [onOpenProfile]). The "Momenty"
 * sub-tab is [momentsContent] (P17 lives in `:feature:moments`; `:app` passes its `MomentsTabContent`).
 */
public fun NavGraphBuilder.notesGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    momentsContent: @Composable (Modifier) -> Unit,
) {
    composable<NotesRoute> { entry ->
        val requestedTab by entry.savedStateHandle.getStateFlow<String?>(REQUESTED_TAB_KEY, null).collectAsState()
        NotesRouteScreen(
            requestedTab = requestedTab?.let { name -> NotesTab.entries.firstOrNull { it.name == name } },
            onConsumeRequestedTab = { entry.savedStateHandle[REQUESTED_TAB_KEY] = null },
            onOpenHelp = onOpenHelp,
            onOpenProfile = onOpenProfile,
            onOpenArchivedCycle = { cycleId -> navController.navigate(ArchivedCycleRoute(cycleId)) },
            onOpenSessionPreview = { navController.navigate(SessionPreviewRoute) },
            momentsContent = momentsContent,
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
