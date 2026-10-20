package pl.thelpy.feature.help.navigation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import kotlinx.serialization.Serializable
import pl.thelpy.feature.help.R

public const val HELP_DEEP_LINK: String = "thelpy://help"

/**
 * P28 Pomoc w kryzysie: on the root graph (not the main graph), so it is reachable from onboarding (P02) and without
 * a session; deep link [HELP_DEEP_LINK].
 */
@Serializable
public data object HelpRoute

/** P28. The top bar has back only (no Help/Profile, SPEC §5.2). */
public fun NavGraphBuilder.helpGraph(onBack: () -> Unit) {
    composable<HelpRoute>(
        deepLinks = listOf(navDeepLink<HelpRoute>(basePath = HELP_DEEP_LINK)),
    ) {
        PlaceholderScreen(
            title = stringResource(R.string.help_title),
            screenId = "P28",
            onBack = onBack,
            showTopBarActions = false,
        )
    }
}
