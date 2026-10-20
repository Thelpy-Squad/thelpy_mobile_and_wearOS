package pl.thelpy.feature.onboarding.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import kotlinx.serialization.Serializable
import pl.thelpy.feature.onboarding.R

/** Nested graph of the onboarding (SPEC §5.1): the root when no session token is stored. */
@Serializable
public data object OnboardingGraph

/** P01 Powitanie. */
@Serializable
public data object WelcomeRoute

/** P02 Zanim zaczniesz. */
@Serializable
public data object BeforeYouStartRoute

/** P03 Połącz z terapeutą. [sessionExpired]: opened after the server rejected the session (T-045). */
@Serializable
public data class LinkRoute(
    val sessionExpired: Boolean = false,
)

/** P04 Skanowanie QR. */
@Serializable
public data object QrScanRoute

/** P05 Połączono. */
@Serializable
public data object LinkedRoute

/** P06 Połącz zegarek (T-043). */
@Serializable
public data object WatchRoute

/** P07 Zgody (T-043). */
@Serializable
public data object ConsentsRoute

/** P08 Blokada aplikacji (T-043). */
@Serializable
public data object AppLockRoute

/** P09 Pierwszy tydzień (T-043). */
@Serializable
public data object LearningRoute

/**
 * P01–P09. Cross-feature exits are callbacks wired in `:app`: [onOpenHelp] (P02 → P28), [onOpenDataSent]
 * (P07 → P30) and [onFinished] (onboarding done → Dziś; `:app` clears the onboarding back stack).
 * Until T-043, P05 finishes the onboarding; P06–P09 are registered but not yet in the chain.
 */
public fun NavGraphBuilder.onboardingGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenDataSent: () -> Unit,
    onFinished: () -> Unit,
) {
    navigation<OnboardingGraph>(startDestination = WelcomeRoute) {
        linkScreens(navController = navController, onOpenHelp = onOpenHelp, onFinished = onFinished)
        setupScreens(navController = navController, onOpenDataSent = onOpenDataSent, onFinished = onFinished)
    }
}

/** P01–P05 (T-031): welcome, disclaimer, linking. */
private fun NavGraphBuilder.linkScreens(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onFinished: () -> Unit,
) {
    composable<WelcomeRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_welcome),
            screenId = "P01",
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_start) {
                        navController.navigate(BeforeYouStartRoute)
                    },
                ),
        )
    }
    composable<BeforeYouStartRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_before_you_start),
            screenId = "P02",
            onBack = { navController.popBackStack() },
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_helplines, onOpenHelp),
                    placeholderAction(R.string.onboarding_action_next) { navController.navigate(LinkRoute()) },
                ),
        )
    }
    composable<LinkRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_link),
            screenId = "P03",
            onBack = { navController.popBackStack() },
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_scan_qr) { navController.navigate(QrScanRoute) },
                    placeholderAction(R.string.onboarding_action_connect) { navController.navigate(LinkedRoute) },
                ),
        )
    }
    composable<QrScanRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_qr),
            screenId = "P04",
            onBack = { navController.popBackStack() },
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_type_code) { navController.popBackStack() },
                ),
        )
    }
    composable<LinkedRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_linked),
            screenId = "P05",
            actions = listOf(placeholderAction(R.string.onboarding_action_next, onFinished)),
        )
    }
}

/** P06–P09 (T-043): watch, consents, app lock, learning week. */
private fun NavGraphBuilder.setupScreens(
    navController: NavController,
    onOpenDataSent: () -> Unit,
    onFinished: () -> Unit,
) {
    composable<WatchRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_watch),
            screenId = "P06",
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_next) { navController.navigate(ConsentsRoute) },
                ),
        )
    }
    composable<ConsentsRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_consents),
            screenId = "P07",
            onBack = { navController.popBackStack() },
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_data_sent, onOpenDataSent),
                    placeholderAction(R.string.onboarding_action_next) { navController.navigate(AppLockRoute) },
                ),
        )
    }
    composable<AppLockRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_app_lock),
            screenId = "P08",
            onBack = { navController.popBackStack() },
            actions =
                listOf(
                    placeholderAction(R.string.onboarding_action_next) { navController.navigate(LearningRoute) },
                ),
        )
    }
    composable<LearningRoute> {
        OnboardingPlaceholder(
            title = stringResource(R.string.onboarding_title_learning),
            screenId = "P09",
            actions = listOf(placeholderAction(R.string.onboarding_action_go_to_app, onFinished)),
        )
    }
}

/** Onboarding screens have no Help/Profile actions (SPEC §4 C02: "after onboarding"). */
@Composable
private fun OnboardingPlaceholder(
    title: String,
    screenId: String,
    actions: List<PlaceholderAction>,
    onBack: (() -> Unit)? = null,
) {
    PlaceholderScreen(
        title = title,
        screenId = screenId,
        onBack = onBack,
        showTopBarActions = false,
        actions = actions,
    )
}
