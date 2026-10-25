package pl.thelpy.app.debug.export

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Debug builds only (T-065): explanation, export button, consent dialog and the result of the last export. */
@Composable
internal fun SensorCsvExportScreen(
    state: SensorCsvExportUiState,
    onEvent: (SensorCsvExportEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.debug_export_title),
            onBack = onBack,
            showHelp = false,
            showProfile = false,
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(WindowInsets.navigationBars.asPaddingValues())
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.cardGap),
        ) {
            ThelpyBanner(text = stringResource(R.string.debug_export_intro))
            ThelpyBanner(text = stringResource(R.string.debug_export_columns), tone = BannerTone.Privacy)
            ThelpyButton(
                text = stringResource(R.string.debug_export_button),
                onClick = { onEvent(SensorCsvExportEvent.ExportClicked) },
                loading = state == SensorCsvExportUiState.Exporting,
                fullWidth = true,
            )
            ExportResult(state)
        }
    }
    if (state == SensorCsvExportUiState.Consent) {
        ConsentDialog(onEvent)
    }
}

@Composable
private fun ExportResult(state: SensorCsvExportUiState) {
    val text =
        when (state) {
            is SensorCsvExportUiState.Exported -> {
                pluralStringResource(R.plurals.debug_export_done, state.rows, state.rows) + " " +
                    pluralStringResource(R.plurals.debug_export_done_raw, state.beats, state.beats)
            }

            SensorCsvExportUiState.Empty -> {
                stringResource(R.string.debug_export_empty)
            }

            SensorCsvExportUiState.Error -> {
                stringResource(R.string.debug_export_error)
            }

            SensorCsvExportUiState.Idle, SensorCsvExportUiState.Consent, SensorCsvExportUiState.Exporting -> {
                null
            }
        }
    if (text != null) {
        Text(text = text, style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textPrimary)
    }
}

@Composable
private fun ConsentDialog(onEvent: (SensorCsvExportEvent) -> Unit) {
    val colors = ThelpyTheme.colors
    AlertDialog(
        onDismissRequest = { onEvent(SensorCsvExportEvent.ConsentDismissed) },
        confirmButton = {
            ThelpyButton(
                text = stringResource(R.string.debug_export_consent_confirm),
                onClick = { onEvent(SensorCsvExportEvent.ConsentConfirmed) },
            )
        },
        dismissButton = {
            ThelpyButton(
                text = stringResource(R.string.debug_export_consent_cancel),
                onClick = { onEvent(SensorCsvExportEvent.ConsentDismissed) },
                variant = ThelpyButtonVariant.Text,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.debug_export_consent_title),
                style = ThelpyTheme.typography.title,
            )
        },
        text = { Text(text = stringResource(R.string.debug_export_consent_text), style = ThelpyTheme.typography.body) },
        containerColor = colors.surface,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
    )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SensorCsvExportScreenPreview() {
    ThelpyTheme {
        SensorCsvExportScreen(
            state = SensorCsvExportUiState.Exported(rows = 2880, beats = 104_000),
            onEvent = {},
            onBack = {},
        )
    }
}

@Preview(name = "consent")
@Composable
private fun SensorCsvExportConsentPreview() {
    ThelpyTheme { SensorCsvExportScreen(state = SensorCsvExportUiState.Consent, onEvent = {}, onBack = {}) }
}
