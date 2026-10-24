package pl.thelpy.feature.onboarding.watch

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold
import pl.thelpy.feature.onboarding.ui.announced

/**
 * P06 route: [onNext] continues to P07 (also when the patient skips the watch for now). With [onBack] the screen is
 * opened from P29 outside the onboarding (D-083): back arrow, "Gotowe" when connected, no skip.
 */
@Composable
internal fun WatchScreenRoute(
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    viewModel: WatchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WatchScreen(state = state, onEvent = viewModel::onEvent, onNext = onNext, modifier = modifier, onBack = onBack)
}

/**
 * P06 Połącz zegarek (SPEC §5.2): watch illustration, pairing steps, connection status. Connected → "Dalej"; while
 * searching and without a watch → Text "Pomiń na razie" (the app works without a watch: moments are marked manually).
 * No back arrow in the onboarding: the phone is linked (like P05). Opened from P29 ([onBack] set, D-083): back arrow,
 * connected → "Gotowe" ([onNext]), no skip (back is the way out).
 */
@Composable
internal fun WatchScreen(
    state: WatchUiState,
    onEvent: (WatchEvent) -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThelpyTheme.colors
    val fromProfile = onBack != null
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_watch_title),
        onBack = onBack,
        bottomBar = {
            when (state) {
                is WatchUiState.Connected -> {
                    ThelpyButton(
                        text =
                            stringResource(
                                if (fromProfile) R.string.onboarding_watch_done else R.string.onboarding_action_next,
                            ),
                        onClick = onNext,
                        fullWidth = true,
                    )
                }

                WatchUiState.Searching -> {
                    if (!fromProfile) SkipButton(onNext)
                }

                WatchUiState.NotFound -> {
                    ThelpyButton(
                        text = stringResource(R.string.onboarding_watch_search_again),
                        onClick = { onEvent(WatchEvent.SearchAgain) },
                        variant = ThelpyButtonVariant.Tonal,
                        fullWidth = true,
                    )
                    if (!fromProfile) SkipButton(onNext)
                }
            }
        },
    ) {
        WatchIllustration(modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(
            text = stringResource(R.string.onboarding_watch_intro),
            style = ThelpyTheme.typography.body,
            color = colors.textPrimary,
        )
        Text(
            text = stringResource(R.string.onboarding_watch_steps_title),
            modifier = Modifier.semantics { heading() },
            style = ThelpyTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m)) {
            PairingSteps.forEachIndexed { index, step -> PairingStep(number = index + 1, text = stringResource(step)) }
        }
        WatchStatus(state, fromProfile = fromProfile)
    }
}

private val PairingSteps =
    listOf(
        R.string.onboarding_watch_step_pair,
        R.string.onboarding_watch_step_install,
        R.string.onboarding_watch_step_wear,
    )

@Composable
private fun SkipButton(
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThelpyButton(
        text = stringResource(R.string.onboarding_watch_skip),
        onClick = onSkip,
        modifier = modifier,
        variant = ThelpyButtonVariant.Text,
        fullWidth = true,
    )
}

/** Decorative: a calm circle with the watch icon (no semantics). */
@Composable
private fun WatchIllustration(modifier: Modifier = Modifier) {
    val colors = ThelpyTheme.colors
    val sizes = ThelpyTheme.sizes
    Box(
        modifier =
            modifier
                .size(sizes.buttonHeight * 2)
                .background(colors.primaryContainer, ThelpyTheme.shapes.full),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ThelpyIcons.Watch,
            contentDescription = null,
            modifier = Modifier.size(sizes.buttonHeight),
            tint = colors.onPrimaryContainer,
        )
    }
}

@Composable
private fun PairingStep(
    number: Int,
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    // One stop per step for TalkBack ("1 Sparuj zegarek…"); the badge grows with the font scale.
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier =
                Modifier
                    .sizeIn(minWidth = ThelpyTheme.sizes.chipHeight, minHeight = ThelpyTheme.sizes.chipHeight)
                    .background(colors.surfaceMuted, ThelpyTheme.shapes.full),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = ThelpyTheme.typography.label,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
        }
        Text(
            text = text,
            modifier = Modifier.weight(1f).padding(top = ThelpyTheme.spacing.s),
            style = ThelpyTheme.typography.body,
            color = colors.textPrimary,
        )
    }
}

/** Connection status, announced politely when it changes. */
@Composable
private fun WatchStatus(
    state: WatchUiState,
    fromProfile: Boolean,
    modifier: Modifier = Modifier,
) {
    val statusModifier = modifier.announced()
    when (state) {
        WatchUiState.NotFound -> {
            ThelpyBanner(
                title = stringResource(R.string.onboarding_watch_not_found_title),
                text =
                    stringResource(
                        if (fromProfile) {
                            R.string.onboarding_watch_not_found_body_profile
                        } else {
                            R.string.onboarding_watch_not_found_body
                        },
                    ),
                tone = BannerTone.Neutral,
                modifier = statusModifier,
            )
        }

        WatchUiState.Searching -> {
            StatusRow(text = stringResource(R.string.onboarding_watch_searching), connected = false, statusModifier)
        }

        is WatchUiState.Connected -> {
            StatusRow(
                text = stringResource(R.string.onboarding_watch_connected, state.modelName),
                connected = true,
                modifier = statusModifier,
            )
        }
    }
}

@Composable
private fun StatusRow(
    text: String,
    connected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.medium
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(if (connected) colors.primaryContainer else colors.surface, shape)
                .border(ThelpyTheme.sizes.border, if (connected) colors.primaryContainer else colors.outline, shape)
                .padding(ThelpyTheme.spacing.cardPadding),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (connected) ThelpyIcons.Check else ThelpyIcons.Watch,
            contentDescription = null,
            tint = if (connected) colors.onPrimaryContainer else colors.textSecondary,
        )
        Text(
            text = text,
            style = ThelpyTheme.typography.titleSmall,
            color = if (connected) colors.onPrimaryContainer else colors.textPrimary,
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun WatchScreenPreview() {
    ThelpyTheme {
        WatchScreen(state = WatchUiState.Connected("Galaxy Watch8"), onEvent = {}, onNext = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun WatchScreenFromProfilePreview() {
    ThelpyTheme {
        WatchScreen(state = WatchUiState.NotFound, onEvent = {}, onNext = {}, onBack = {})
    }
}
