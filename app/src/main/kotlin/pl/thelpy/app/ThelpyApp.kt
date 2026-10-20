package pl.thelpy.app

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.util.Consumer
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import pl.thelpy.app.navigation.AppScaffold
import pl.thelpy.app.navigation.ThelpyNavHost
import pl.thelpy.app.navigation.TopLevelTab
import pl.thelpy.app.navigation.hasLinkScreenInBackStack
import pl.thelpy.app.navigation.hasMainGraphInBackStack
import pl.thelpy.app.navigation.navigateToOnboarding
import pl.thelpy.app.navigation.navigateToTab
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Root of the UI, hosted by [MainActivity], wrapped in [ThelpyTheme]. */
@Composable
internal fun ThelpyApp(
    uiState: AppUiState,
    modifier: Modifier = Modifier,
) {
    ThelpyTheme {
        when (uiState) {
            // Same color as the splash window background; lasts only until the session is read from DataStore.
            AppUiState.Loading -> Box(modifier.fillMaxSize().background(ThelpyTheme.colors.background))

            is AppUiState.Content -> ThelpyAppContent(state = uiState, modifier = modifier)
        }
    }
}

@Composable
private fun ThelpyAppContent(
    state: AppUiState.Content,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    // Root decision at start only; afterwards onboarding finishes itself and sign-out is handled below.
    val startInMain = rememberSaveable { state.session == AppSession.LINKED }
    NewIntentDeepLinks(navController)

    // Signed out (delete-all), expired session, or a deep link into the main graph without a session. An expired
    // session always lands on P03 with the explanation (T-045), also when the activity starts after the expiry.
    LaunchedEffect(navController, state.session) {
        when {
            state.session == AppSession.EXPIRED && !navController.hasLinkScreenInBackStack() -> {
                navController.navigateToOnboarding(sessionExpired = true)
            }

            state.session != AppSession.LINKED && navController.hasMainGraphInBackStack() -> {
                navController.navigateToOnboarding(sessionExpired = state.session == AppSession.EXPIRED)
            }
        }
    }

    val entry by navController.currentBackStackEntryAsState()
    val currentTab = TopLevelTab.entries.firstOrNull { tab -> entry?.destination?.hasRoute(tab.route::class) == true }
    // The therapist disabled the widget behind the open tab: back to Dziś (local data stays).
    LaunchedEffect(currentTab, state.tabs) {
        if (currentTab != null && currentTab !in state.tabs) navController.navigateToTab(TopLevelTab.TODAY)
    }

    AppScaffold(
        tabs = state.tabs,
        selected = currentTab,
        onSelect = navController::navigateToTab,
        modifier = modifier,
    ) {
        ThelpyNavHost(navController = navController, startInMain = startInMain, modifier = Modifier.fillMaxSize())
    }
}

/** `thelpy://…` intents delivered to the running activity (singleTop); the launch intent is handled by the NavHost. */
@Composable
private fun NewIntentDeepLinks(navController: NavHostController) {
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(activity, navController) {
        val listener = Consumer<Intent> { intent -> navController.handleDeepLink(intent) }
        activity?.addOnNewIntentListener(listener)
        onDispose { activity?.removeOnNewIntentListener(listener) }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyAppPreview() {
    ThelpyApp(uiState = AppUiState.Content(session = AppSession.SIGNED_OUT, tabs = listOf(TopLevelTab.TODAY)))
}
