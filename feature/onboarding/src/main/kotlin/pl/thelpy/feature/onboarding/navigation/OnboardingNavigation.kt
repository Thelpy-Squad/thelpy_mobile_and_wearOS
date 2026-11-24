package pl.thelpy.feature.onboarding.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import pl.thelpy.feature.onboarding.applock.AppLockScreenRoute
import pl.thelpy.feature.onboarding.beforeyoustart.BeforeYouStartScreenRoute
import pl.thelpy.feature.onboarding.consents.ConsentsScreenRoute
import pl.thelpy.feature.onboarding.learning.LearningScreenRoute
import pl.thelpy.feature.onboarding.link.LinkScreenRoute
import pl.thelpy.feature.onboarding.linked.LinkedScreenRoute
import pl.thelpy.feature.onboarding.qr.QrScanScreenRoute
import pl.thelpy.feature.onboarding.watch.WatchScreenRoute
import pl.thelpy.feature.onboarding.welcome.WelcomeScreen

/** Nested graph of the onboarding up to linking, P01–P05 (SPEC §5.1): the root when no session token is stored. */
@Serializable
public data object OnboardingGraph

/**
 * Nested graph of the setup after linking, P06–P09. A sibling of [OnboardingGraph] on the root, so `:app` can start
 * here when a session is stored but the onboarding was not completed (the app was closed during P06–P09).
 */
@Serializable
public data object OnboardingSetupGraph

/** P01 Powitanie. */
@Serializable
public data object WelcomeRoute

/** P02 Zanim zaczniesz. */
@Serializable
public data object BeforeYouStartRoute

/**
 * P03 Połącz z terapeutą. [sessionExpired]: opened after the server ended the session (T-045); [accountDeleted]:
 * because the therapist deleted the account (D-099, implies [sessionExpired]).
 */
@Serializable
public data class LinkRoute(
    val sessionExpired: Boolean = false,
    val accountDeleted: Boolean = false,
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

/**
 * P06 Połącz zegarek opened from P29 "Połącz zegarek ponownie" (D-083): the same screen outside the onboarding, for a
 * patient who skipped the watch or paired a new one. Back (or "Gotowe") returns; P07–P09 and `onboardingCompleted` are
 * untouched.
 */
@Serializable
public data object WatchPairingRoute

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
 * P01–P09 as two root-level graphs: [OnboardingGraph] (P01–P05) and [OnboardingSetupGraph] (P06–P09). Cross-feature
 * exits are callbacks wired in `:app`: [onOpenHelp] (P02 → P28), [onOpenDataSent] (P07 → P30) and [onFinished] (P09:
 * onboarding completed and stored → Dziś; `:app` clears the onboarding back stack).
 */
public fun NavGraphBuilder.onboardingGraph(
    navController: NavController,
    onOpenHelp: () -> Unit,
    onOpenDataSent: () -> Unit,
    onFinished: () -> Unit,
) {
    navigation<OnboardingGraph>(startDestination = WelcomeRoute) {
        linkScreens(navController = navController, onOpenHelp = onOpenHelp)
    }
    navigation<OnboardingSetupGraph>(startDestination = WatchRoute) {
        setupScreens(navController = navController, onOpenDataSent = onOpenDataSent, onFinished = onFinished)
    }
}

/** Key in P03's back stack entry under which P04 hands over a scanned link code (T-080). */
private const val SCANNED_CODE_KEY = "scannedLinkCode"

/** P01–P05 (T-031): welcome, disclaimer, linking. */
private fun NavGraphBuilder.linkScreens(
    navController: NavController,
    onOpenHelp: () -> Unit,
) {
    composable<WelcomeRoute> {
        WelcomeScreen(onStart = { navController.navigate(BeforeYouStartRoute) })
    }
    composable<BeforeYouStartRoute> {
        BeforeYouStartScreenRoute(
            onBack = { navController.popBackStack() },
            onOpenHelp = onOpenHelp,
            onNext = { navController.navigate(LinkRoute()) },
        )
    }
    composable<LinkRoute> { entry ->
        // After an expired session P03 is the only screen: no back arrow, system back leaves the app.
        val route = entry.toRoute<LinkRoute>()
        val sessionExpired = route.sessionExpired || route.accountDeleted
        val scannedCode by entry.savedStateHandle
            .getStateFlow<String?>(SCANNED_CODE_KEY, null)
            .collectAsStateWithLifecycle()
        LinkScreenRoute(
            onBack = if (sessionExpired) null else ({ navController.popBackStack() }),
            onScanQr = { navController.navigate(QrScanRoute) { launchSingleTop = true } },
            // Linked: the steps before P05 are done, back from P05 leaves the app instead of returning to P03.
            onLink = {
                navController.navigate(LinkedRoute) {
                    popUpTo<OnboardingGraph> { inclusive = false }
                }
            },
            scannedCode = scannedCode,
            onScannedCodeClear = { entry.savedStateHandle[SCANNED_CODE_KEY] = null },
            accountDeleted = route.accountDeleted,
        )
    }
    composable<QrScanRoute> {
        // A scanned code goes back to P03, which links it like a typed one (same errors, same loading state).
        QrScanScreenRoute(
            onBack = { navController.popBackStack() },
            onEnterCode = { navController.popBackStack() },
            onCodeScan = { code ->
                navController.previousBackStackEntry?.savedStateHandle?.set(SCANNED_CODE_KEY, code)
                navController.popBackStack()
            },
        )
    }
    composable<LinkedRoute> {
        LinkedScreenRoute(onNext = { navController.navigate(OnboardingSetupGraph) { launchSingleTop = true } })
    }
}

/** P06–P09 (T-043): watch, consents, app lock, learning week; P09 completes the onboarding. */
private fun NavGraphBuilder.setupScreens(
    navController: NavController,
    onOpenDataSent: () -> Unit,
    onFinished: () -> Unit,
) {
    composable<WatchRoute> {
        WatchScreenRoute(onNext = { navController.navigate(ConsentsRoute) { launchSingleTop = true } })
    }
    composable<ConsentsRoute> {
        ConsentsScreenRoute(
            onBack = { navController.popBackStack() },
            onOpenDataInfo = onOpenDataSent,
            onNext = { navController.navigate(AppLockRoute) { launchSingleTop = true } },
        )
    }
    composable<AppLockRoute> {
        AppLockScreenRoute(
            onBack = { navController.popBackStack() },
            onNext = { navController.navigate(LearningRoute) { launchSingleTop = true } },
        )
    }
    composable<LearningRoute> {
        LearningScreenRoute(onFinish = onFinished)
    }
}

/**
 * [WatchPairingRoute] (D-083). Registered by `:app` inside the main graph (it needs a session, like P29); [onDone] is
 * both the back arrow and "Gotowe".
 */
public fun NavGraphBuilder.watchPairingScreen(onDone: () -> Unit) {
    composable<WatchPairingRoute> {
        WatchScreenRoute(onNext = onDone, onBack = onDone)
    }
}
