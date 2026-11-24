package pl.thelpy.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.navigation
import kotlinx.serialization.Serializable
import pl.thelpy.app.AppSession
import pl.thelpy.app.AppStart
import pl.thelpy.feature.calendar.navigation.CalendarRoute
import pl.thelpy.feature.calendar.navigation.calendarGraph
import pl.thelpy.feature.help.navigation.HelpRoute
import pl.thelpy.feature.help.navigation.helpGraph
import pl.thelpy.feature.moments.list.MomentsTabContent
import pl.thelpy.feature.moments.navigation.MomentDescribeRoute
import pl.thelpy.feature.moments.navigation.MomentDetailRoute
import pl.thelpy.feature.moments.navigation.MomentSettingsRoute
import pl.thelpy.feature.moments.navigation.momentsGraph
import pl.thelpy.feature.notes.NotesTab
import pl.thelpy.feature.notes.navigation.SessionPreviewRoute
import pl.thelpy.feature.notes.navigation.notesGraph
import pl.thelpy.feature.notes.navigation.showNotesTab
import pl.thelpy.feature.onboarding.navigation.LinkRoute
import pl.thelpy.feature.onboarding.navigation.OnboardingGraph
import pl.thelpy.feature.onboarding.navigation.OnboardingSetupGraph
import pl.thelpy.feature.onboarding.navigation.WatchPairingRoute
import pl.thelpy.feature.onboarding.navigation.onboardingGraph
import pl.thelpy.feature.onboarding.navigation.watchPairingScreen
import pl.thelpy.feature.rating.navigation.RatingGraph
import pl.thelpy.feature.rating.navigation.ratingGraph
import pl.thelpy.feature.settings.navigation.DataSentRoute
import pl.thelpy.feature.settings.navigation.ProfileRoute
import pl.thelpy.feature.settings.navigation.settingsGraph
import pl.thelpy.feature.tasks.navigation.tasksGraph
import pl.thelpy.feature.today.navigation.TodayRoute
import pl.thelpy.feature.today.navigation.todayGraph

/**
 * The app's navigation graph (docs/agent/NAVIGATION.md): onboarding, the main graph and Help (P28) on the root so it is
 * reachable with and without a session. Features never navigate to each other; every cross-feature exit is wired here.
 * [start] is fixed for the lifetime of the host; later session changes are handled by [navigateToOnboarding].
 */
@Composable
internal fun ThelpyNavHost(
    navController: NavHostController,
    start: AppStart,
    modifier: Modifier = Modifier,
) {
    val openHelp = { navController.navigate(HelpRoute) { launchSingleTop = true } }
    val openProfile = { navController.navigate(ProfileRoute) { launchSingleTop = true } }
    val openCalendar = { navController.navigate(CalendarRoute) { launchSingleTop = true } }
    NavHost(
        navController = navController,
        startDestination =
            when (start) {
                AppStart.ONBOARDING -> OnboardingGraph
                AppStart.SETUP -> OnboardingSetupGraph
                AppStart.MAIN -> MainGraph
            },
        modifier = modifier,
    ) {
        onboardingGraph(
            navController = navController,
            onOpenHelp = openHelp,
            onOpenDataSent = { navController.navigate(DataSentRoute) },
            onFinished = navController::navigateToMain,
        )
        navigation<MainGraph>(startDestination = TodayRoute) {
            todayGraph(
                onOpenHelp = openHelp,
                onOpenProfile = openProfile,
                onOpenRating = { navController.navigate(RatingGraph) },
                onOpenMoments = { navController.navigateToNotesTab(NotesTab.MOMENTS) },
                onOpenTherapy = { navController.navigateToTab(TopLevelTab.THERAPY) },
                onOpenNotes = { navController.navigateToNotesTab(NotesTab.NOTE) },
                onOpenCalendar = openCalendar,
                onDescribeMoment = { momentId -> navController.navigate(MomentDescribeRoute(momentId)) },
            )
            ratingGraph(
                navController = navController,
                onOpenHelp = openHelp,
                onOpenProfile = openProfile,
                onFinished = { navController.popBackStack(TodayRoute, inclusive = false) },
                onOpenCalendar = openCalendar,
            )
            calendarGraph(
                navController = navController,
                onOpenHelp = openHelp,
                onOpenProfile = openProfile,
                onRateToday = { navController.navigate(RatingGraph) },
            )
            momentsGraph(navController = navController, onOpenHelp = openHelp, onOpenProfile = openProfile)
            tasksGraph(
                navController = navController,
                onOpenHelp = openHelp,
                onOpenProfile = openProfile,
                onOpenSessionPreview = { navController.navigate(SessionPreviewRoute) },
            )
            notesGraph(
                navController = navController,
                onOpenHelp = openHelp,
                onOpenProfile = openProfile,
                momentsContent = { contentModifier ->
                    MomentsTabContent(
                        onDescribe = { momentId -> navController.navigate(MomentDescribeRoute(momentId)) },
                        onOpenDetail = { momentId -> navController.navigate(MomentDetailRoute(momentId)) },
                        onOpenSettings = { navController.navigate(MomentSettingsRoute) },
                        modifier = contentModifier,
                    )
                },
            )
            settingsGraph(
                navController = navController,
                onOpenHelp = openHelp,
                onOpenMomentSettings = { navController.navigate(MomentSettingsRoute) { launchSingleTop = true } },
                onPairWatch = { navController.navigate(WatchPairingRoute) { launchSingleTop = true } },
            )
            // P06 from P29 (D-083): back and "Gotowe" return to the profile, the onboarding is not re-run.
            watchPairingScreen(onDone = { navController.popBackStack() })
        }
        helpGraph(onBack = { navController.popBackStack() })
    }
}

/** Nested graph of everything that needs a session (SPEC §5.1 "Main graph"); starts on Dziś. */
@Serializable
internal data object MainGraph

/**
 * Switches bottom tabs: one back stack entry per tab on top of Dziś, each tab keeps its own state (standard Material
 * bottom navigation behaviour).
 */
internal fun NavController.navigateToTab(tab: TopLevelTab) {
    navigate(tab.route) {
        popUpTo<TodayRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** The Notes tab with one of its sub-tabs selected (Dziś cards "Zobacz momenty" and the notes card). */
internal fun NavController.navigateToNotesTab(tab: NotesTab) {
    navigateToTab(TopLevelTab.NOTES)
    showNotesTab(tab)
}

/** Onboarding completed (P09): Dziś becomes the only entry (back leaves the app). */
internal fun NavController.navigateToMain() {
    navigate(MainGraph) {
        popUpTo(graph.id) { inclusive = true }
    }
}

/**
 * Signed out, data deleted, session expired or account deleted: the onboarding (or P03 with an explanation) replaces
 * everything.
 */
internal fun NavController.navigateToOnboarding(session: AppSession) {
    val route: Any =
        when (session) {
            AppSession.EXPIRED -> LinkRoute(sessionExpired = true)
            AppSession.ACCOUNT_DELETED -> LinkRoute(sessionExpired = true, accountDeleted = true)
            AppSession.SIGNED_OUT, AppSession.LINKED -> OnboardingGraph
        }
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
}

/**
 * Whether any entry of the back stack needs a session: the main graph (also after a deep link without a session) or the
 * onboarding setup P06–P09.
 */
internal fun NavController.hasSessionGraphInBackStack(): Boolean =
    runCatching { getBackStackEntry<MainGraph>() }.isSuccess ||
        runCatching { getBackStackEntry<OnboardingSetupGraph>() }.isSuccess

/** Whether P03 is on the back stack (the expired-session landing, or the user is already linking again). */
internal fun NavController.hasLinkScreenInBackStack(): Boolean =
    runCatching {
        getBackStackEntry<LinkRoute>()
    }.isSuccess
