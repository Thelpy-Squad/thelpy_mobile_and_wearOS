package pl.thelpy.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

internal const val SHELL_PLACEHOLDER_TAG = "shell_placeholder"

/** App navigation graph. T-030 replaces the placeholder with the root decision and the feature graphs. */
@Composable
internal fun ThelpyNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = ShellPlaceholderRoute,
        modifier = modifier,
    ) {
        composable<ShellPlaceholderRoute> {
            Box(Modifier.fillMaxSize().testTag(SHELL_PLACEHOLDER_TAG))
        }
    }
}
