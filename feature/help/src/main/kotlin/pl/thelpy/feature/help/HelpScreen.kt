package pl.thelpy.feature.help

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.HelplineRow
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Helpline

/** P28: opens the dialer (`ACTION_DIAL`) or the browser for a chat; if no app can handle it, says so calmly. */
@Composable
internal fun HelpRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HelpViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            val (intent, failure) =
                when (effect) {
                    is HelpEffect.Dial -> {
                        val uri = Uri.fromParts("tel", dialable(effect.number), null)
                        Intent(Intent.ACTION_DIAL, uri) to resources.getString(R.string.help_no_dialer, effect.number)
                    }

                    is HelpEffect.OpenUrl -> {
                        Intent(Intent.ACTION_VIEW, Uri.parse(effect.url)) to
                            resources.getString(R.string.help_no_browser, effect.url)
                    }
                }
            val opened = context.tryStart(intent)
            if (!opened) launch { snackbarHostState.showSnackbar(failure) }
        }
    }
    HelpScreen(
        state = state,
        onEvent = { event -> if (event == HelpEvent.Back) onBack() else viewModel.onEvent(event) },
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )
}

/** The `tel:` URI takes digits (and `+`) only: "800 70 22 22" → "800702222". */
private fun dialable(number: String): String = number.filter { it.isDigit() || it == '+' }

private fun Context.tryStart(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

@Composable
internal fun HelpScreen(
    state: HelpUiState,
    onEvent: (HelpEvent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.help_title),
            onBack = { onEvent(HelpEvent.Back) },
            showHelp = false,
            showProfile = false,
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(
                            start = ThelpyTheme.spacing.screenHorizontal,
                            end = ThelpyTheme.spacing.screenHorizontal,
                            top = ThelpyTheme.spacing.s,
                            bottom = ThelpyTheme.spacing.section,
                        ),
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap),
            ) {
                Text(
                    text = stringResource(R.string.help_intro),
                    style = ThelpyTheme.typography.body,
                    color = ThelpyTheme.colors.textPrimary,
                    modifier = Modifier.padding(bottom = ThelpyTheme.spacing.s),
                )
                when (state) {
                    HelpUiState.Loading -> Unit
                    is HelpUiState.Content -> state.helplines.forEach { HelplineItem(it, onEvent) }
                    HelpUiState.Error -> EmergencyFallback(onEvent)
                }
                ThelpyBanner(
                    text = stringResource(R.string.help_not_monitored),
                    tone = BannerTone.Neutral,
                    modifier = Modifier.padding(top = ThelpyTheme.spacing.s),
                )
            }
            ThelpySnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(ThelpyTheme.spacing.s),
            )
        }
    }
}

@Composable
private fun HelplineItem(
    helpline: Helpline,
    onEvent: (HelpEvent) -> Unit,
) {
    HelplineRow(
        name = helpline.name,
        number = helpline.number,
        availability = helpline.availability,
        emphasized = helpline.emphasized,
        chatLabel = helpline.chatLabel?.takeIf { helpline.chatUrl != null },
        onCall = { onEvent(HelpEvent.Call(helpline.number)) },
        onChat = { onEvent(HelpEvent.OpenChat(helpline)) },
    )
}

/** Even if the list cannot be read, 112 is always there. */
@Composable
private fun EmergencyFallback(onEvent: (HelpEvent) -> Unit) {
    val number = stringResource(R.string.help_emergency_number)
    HelplineRow(
        name = stringResource(R.string.help_emergency_name),
        number = number,
        availability = stringResource(R.string.help_emergency_availability),
        emphasized = true,
        onCall = { onEvent(HelpEvent.Call(number)) },
    )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun HelpScreenPreview() {
    ThelpyTheme {
        HelpScreen(state = HelpUiState.Content(HelpPreviewData.bundled), onEvent = {})
    }
}

@Preview(name = "error")
@Composable
private fun HelpScreenErrorPreview() {
    ThelpyTheme {
        HelpScreen(state = HelpUiState.Error, onEvent = {})
    }
}

/** SPEC §9.4 list (the bundled fallback = default fixture) for previews and screenshot tests. */
internal object HelpPreviewData {
    val bundled: List<Helpline> =
        listOf(
            Helpline("h-112", "Numer alarmowy", "112", "Gdy zagrożone jest zdrowie lub życie", null, null, true, 1),
            Helpline(
                "h-116123",
                "Kryzysowy Telefon Zaufania dla dorosłych",
                "116 123",
                "Bezpłatny i anonimowy",
                "116sos.pl",
                "https://116sos.pl",
                false,
                2,
            ),
            Helpline(
                "h-800702222",
                "Centrum Wsparcia dla Osób Dorosłych w Kryzysie Psychicznym",
                "800 70 22 22",
                "Całodobowo",
                "centrumwsparcia.pl",
                "https://centrumwsparcia.pl",
                false,
                3,
            ),
            Helpline(
                "h-116111",
                "Telefon Zaufania dla Dzieci i Młodzieży",
                "116 111",
                "Całodobowo",
                "116111.pl",
                "https://116111.pl",
                false,
                4,
            ),
        )
}
