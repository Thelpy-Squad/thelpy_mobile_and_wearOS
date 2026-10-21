package pl.thelpy.feature.settings.datasent

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.data.repository.SentDataSummary
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.settings.R
import pl.thelpy.feature.settings.ui.SettingsScaffold
import pl.thelpy.feature.settings.ui.SettingsSection
import pl.thelpy.feature.settings.ui.polishPluralStringResource

/** P30 destination (from P29 and from onboarding P07). */
@Composable
internal fun DataSentRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DataSentViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DataSentScreen(state = state, onBack = onBack, onOpenHelp = onOpenHelp, modifier = modifier)
}

/**
 * P30 Co jest wysyłane (SPEC §5.2, copy §6): "Zostaje na telefonie", "Trafia na serwer", "Kiedy widzi to terapeuta",
 * then the counts of what already left this phone (from the outbox history; never content). Stateless.
 */
@Composable
internal fun DataSentScreen(
    state: DataSentUiState,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state as? DataSentUiState.Content
    SettingsScaffold(
        title = stringResource(R.string.settings_title_data_sent),
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        modifier = modifier,
        content =
            content?.let {
                {
                    ThelpyBanner(
                        title = stringResource(R.string.settings_sent_stays_title),
                        text = stringResource(R.string.settings_sent_stays_body),
                        tone = BannerTone.Privacy,
                    )
                    InfoSection(R.string.settings_sent_server_title, R.string.settings_sent_server_body)
                    InfoSection(R.string.settings_sent_when_title, R.string.settings_sent_when_body)
                    SentHistory(it.sent)
                }
            },
    )
}

@Composable
private fun InfoSection(
    @StringRes title: Int,
    @StringRes body: Int,
) {
    SettingsSection(title = stringResource(title)) {
        Text(
            text = stringResource(body),
            style = ThelpyTheme.typography.body,
            color = ThelpyTheme.colors.textPrimary,
        )
    }
}

@Composable
private fun SentHistory(sent: SentDataSummary) {
    SettingsSection(title = stringResource(R.string.settings_sent_history_title)) {
        if (sent.isEmpty) {
            HistoryLine(stringResource(R.string.settings_sent_history_empty))
        } else {
            if (sent.taskCompletions > 0) {
                HistoryLine(
                    polishPluralStringResource(
                        R.plurals.settings_sent_history_tasks,
                        sent.taskCompletions,
                        sent.taskCompletions,
                    ),
                )
            }
            if (sent.momentCounterDays > 0) {
                HistoryLine(
                    polishPluralStringResource(
                        R.plurals.settings_sent_history_counters,
                        sent.momentCounterDays,
                        sent.momentCounterDays,
                    ),
                )
            }
            if (sent.sharedNotes > 0) {
                HistoryLine(
                    polishPluralStringResource(
                        R.plurals.settings_sent_history_notes,
                        sent.sharedNotes,
                        sent.sharedNotes,
                    ),
                )
            }
        }
    }
}

@Composable
private fun HistoryLine(text: String) {
    Text(text = text, style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textSecondary)
}

internal object DataSentPreviewData {
    val nothingSent: DataSentUiState.Content = DataSentUiState.Content(SentDataSummary())

    val withHistory: DataSentUiState.Content =
        DataSentUiState.Content(SentDataSummary(taskCompletions = 5, momentCounterDays = 3, sharedNotes = 1))
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DataSentScreenPreview() {
    ThelpyTheme {
        DataSentScreen(state = DataSentPreviewData.withHistory, onBack = {}, onOpenHelp = {})
    }
}
