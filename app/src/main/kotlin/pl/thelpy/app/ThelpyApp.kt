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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.util.Consumer
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import pl.thelpy.app.lock.AppLockEvent
import pl.thelpy.app.lock.AppLockScreen
import pl.thelpy.app.lock.AppLockUiState
import pl.thelpy.app.navigation.AppScaffold
import pl.thelpy.app.navigation.ThelpyNavHost
import pl.thelpy.app.navigation.TopLevelTab
import pl.thelpy.app.navigation.hasLinkScreenInBackStack
import pl.thelpy.app.navigation.hasSessionGraphInBackStack
import pl.thelpy.app.navigation.navigateToOnboarding
import pl.thelpy.app.navigation.navigateToTab
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Root of the UI, hosted by [MainActivity], wrapped in [ThelpyTheme]. While the app is locked (T-071) only the lock
 * screen is composed: nothing of the app (including dialogs and sheets, which draw in their own windows) can show
 * through. The back stack and the screens' saved state survive the lock.
 */
@Composable
internal fun ThelpyApp(
    uiState: AppUiState,
    modifier: Modifier = Modifier,
    lockState: AppLockUiState = AppLockUiState.Unlocked,
    onLockEvent: (AppLockEvent) -> Unit = {},
) {
    ThelpyTheme {
        when {
            // Same color as the splash window background; lasts only until session and settings are read.
            uiState is AppUiState.Loading || lockState is AppLockUiState.Loading -> {
                Box(modifier.fillMaxSize().background(ThelpyTheme.colors.background))
            }

            uiState is AppUiState.Content -> {
                ThelpyAppContent(state = uiState, lockState = lockState, onLockEvent = onLockEvent, modifier = modifier)
            }
        }
    }
}

@Composable
private fun ThelpyAppContent(
    state: AppUiState.Content,
    lockState: AppLockUiState,
    onLockEvent: (AppLockEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Above the lock: the back stack (and the entries' view models) stay while the content is not composed.
    val navController = rememberNavController()
    val savedContent = rememberSaveableStateHolder()
    NewIntentDeepLinks(navController, ready = lockState !is AppLockUiState.Locked)

    if (lockState is AppLockUiState.Locked) {
        AppLockScreen(state = lockState, onEvent = onLockEvent, modifier = modifier)
    } else {
        savedContent.SaveableStateProvider(CONTENT_KEY) {
            ThelpyAppNavigation(state = state, navController = navController, modifier = modifier)
        }
    }
}

@Composable
private fun ThelpyAppNavigation(
    state: AppUiState.Content,
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    // Root decision at start only; afterwards onboarding finishes itself and sign-out is handled below.
    val start = rememberSaveable { state.start() }

    // Signed out (delete-all), expired session (also during P06–P09), or a deep link into the main graph without a
    // session. An expired session always lands on P03 with the explanation (T-045), also when the activity starts after
    // the expiry.
    LaunchedEffect(navController, state.session) {
        when {
            state.session == AppSession.EXPIRED && !navController.hasLinkScreenInBackStack() -> {
                navController.navigateToOnboarding(sessionExpired = true)
            }

            state.session != AppSession.LINKED && navController.hasSessionGraphInBackStack() -> {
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
        ThelpyNavHost(navController = navController, start = start, modifier = Modifier.fillMaxSize())
    }
}

/**
 * `thelpy://…` intents delivered to the running activity (singleTop); the launch intent is handled by the NavHost. An
 * intent that arrives while the app is locked is applied after unlocking.
 */
@Composable
private fun NewIntentDeepLinks(
    navController: NavHostController,
    ready: Boolean,
) {
    val activity = LocalActivity.current as? ComponentActivity
    var pending by remember { mutableStateOf<Intent?>(null) }
    val isReady by rememberUpdatedState(ready)
    DisposableEffect(activity, navController) {
        val listener =
            Consumer<Intent> { intent ->
                if (isReady) navController.handleDeepLink(intent) else pending = intent
            }
        activity?.addOnNewIntentListener(listener)
        onDispose { activity?.removeOnNewIntentListener(listener) }
    }
    LaunchedEffect(ready, pending) {
        val intent = pending
        if (ready && intent != null) {
            pending = null
            navController.handleDeepLink(intent)
        }
    }
}

private const val CONTENT_KEY = "app"

@Preview(name = "light")
@Preview(name = "dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyAppPreview() {
    ThelpyApp(uiState = AppUiState.Content(session = AppSession.SIGNED_OUT, tabs = listOf(TopLevelTab.TODAY)))
}
