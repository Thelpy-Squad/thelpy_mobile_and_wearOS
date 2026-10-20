package pl.thelpy.feature.onboarding.navigation

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R

/**
 * Temporary screen for a route whose real screen is not built yet (T-030, docs/agent/NAVIGATION.md). The screen task
 * replaces the call in the graph with its `XxxRoute`; delete this file once no destination of the module uses it.
 */
@Composable
internal fun PlaceholderScreen(
    title: String,
    screenId: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    onBack: (() -> Unit)? = null,
    showTopBarActions: Boolean = true,
    onHelp: () -> Unit = {},
    onProfile: () -> Unit = {},
    actions: List<PlaceholderAction> = emptyList(),
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = title,
            large = large,
            onBack = onBack,
            showHelp = showTopBarActions,
            showProfile = showTopBarActions,
            onHelp = onHelp,
            onProfile = onProfile,
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = ThelpyTheme.spacing.l, vertical = ThelpyTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        ) {
            EmptyState(
                title = stringResource(R.string.onboarding_placeholder_title),
                body = stringResource(R.string.onboarding_placeholder_body, screenId),
            )
            actions.forEach { action ->
                ThelpyButton(
                    text = action.label,
                    onClick = action.onClick,
                    variant = ThelpyButtonVariant.Tonal,
                    fullWidth = true,
                )
            }
        }
    }
}

/** A button of [PlaceholderScreen] that leads to another destination. */
internal data class PlaceholderAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
internal fun placeholderAction(
    @StringRes label: Int,
    onClick: () -> Unit,
): PlaceholderAction = PlaceholderAction(stringResource(label), onClick)

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun PlaceholderScreenPreview() {
    ThelpyTheme {
        PlaceholderScreen(
            title = "Ekran",
            screenId = "P00",
            onBack = {},
            actions = listOf(PlaceholderAction("Dalej") {}),
        )
    }
}
