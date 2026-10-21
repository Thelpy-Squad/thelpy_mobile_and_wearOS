package pl.thelpy.feature.settings.delete

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.settings.R
import pl.thelpy.feature.settings.ui.SettingsScaffold

/** P31 destination. After a successful deletion the app returns to onboarding by itself. */
@Composable
internal fun DeleteDataRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DeleteDataViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DeleteDataScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        modifier = modifier,
    )
}

/**
 * P31 Usuń wszystkie dane (SPEC §5.2): the consequences, "Tego nie da się cofnąć", Destructive "Usuń dane" and Text
 * "Anuluj". Built as a full-screen step instead of a window dialog, so the deleting state survives rotation and can be
 * tested. While deleting, back and "Anuluj" are disabled. If the server cannot be reached nothing is erased; the
 * screen offers "Spróbuj ponownie" and "Usuń tylko z telefonu". Stateless.
 */
@Composable
internal fun DeleteDataScreen(
    state: DeleteDataUiState,
    onEvent: (DeleteDataEvent) -> Unit,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content =
        when (state) {
            is DeleteDataUiState.Content -> state
        }
    BackHandler(enabled = content.deleting) {}
    val spacing = ThelpyTheme.spacing
    SettingsScaffold(
        title = stringResource(R.string.settings_title_delete),
        onBack = { if (!content.deleting) onBack() },
        onOpenHelp = onOpenHelp,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            Text(
                text = stringResource(R.string.settings_delete_intro),
                style = ThelpyTheme.typography.titleSmall,
                color = ThelpyTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Consequence(stringResource(R.string.settings_delete_consequence_phone))
            Consequence(stringResource(R.string.settings_delete_consequence_server))
            Consequence(stringResource(R.string.settings_delete_consequence_link))
        }
        Text(
            text = stringResource(R.string.settings_delete_confirm),
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
        )
        if (content.serverFailed) {
            ThelpyBanner(
                text = stringResource(R.string.settings_delete_server_failed),
                tone = BannerTone.Neutral,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            ThelpyButton(
                text =
                    stringResource(
                        if (content.serverFailed) R.string.settings_delete_retry else R.string.settings_delete_action,
                    ),
                onClick = { onEvent(DeleteDataEvent.Delete) },
                variant = ThelpyButtonVariant.Destructive,
                loading = content.deleting,
                fullWidth = true,
            )
            if (content.serverFailed) {
                ThelpyButton(
                    text = stringResource(R.string.settings_delete_local_only),
                    onClick = { onEvent(DeleteDataEvent.DeleteLocalOnly) },
                    variant = ThelpyButtonVariant.Text,
                    fullWidth = true,
                )
            }
            ThelpyButton(
                text = stringResource(R.string.settings_delete_cancel),
                onClick = onBack,
                variant = ThelpyButtonVariant.Text,
                enabled = !content.deleting,
                fullWidth = true,
            )
        }
        if (content.deleting) {
            Text(
                text = stringResource(R.string.settings_delete_deleting),
                style = ThelpyTheme.typography.bodySmall,
                color = ThelpyTheme.colors.textSecondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun Consequence(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        // The bullet is visual only; TalkBack would otherwise read "•" as its own item.
        Text(
            text = BULLET,
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textSecondary,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(text = text, style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textPrimary)
    }
}

private const val BULLET = "•"

internal object DeleteDataPreviewData {
    val default: DeleteDataUiState.Content = DeleteDataUiState.Content()
    val deleting: DeleteDataUiState.Content = DeleteDataUiState.Content(deleting = true)
    val serverFailed: DeleteDataUiState.Content = DeleteDataUiState.Content(serverFailed = true)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DeleteDataScreenPreview() {
    ThelpyTheme {
        DeleteDataScreen(state = DeleteDataPreviewData.default, onEvent = {}, onBack = {}, onOpenHelp = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DeleteDataScreenFailedPreview() {
    ThelpyTheme {
        DeleteDataScreen(state = DeleteDataPreviewData.serverFailed, onEvent = {}, onBack = {}, onOpenHelp = {})
    }
}
