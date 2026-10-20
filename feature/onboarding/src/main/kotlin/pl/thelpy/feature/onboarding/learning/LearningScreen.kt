package pl.thelpy.feature.onboarding.learning

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold

/** P09 route: [onFinish] leaves the onboarding once the completion flag is stored. */
@Composable
internal fun LearningScreenRoute(
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LearningViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinish by rememberUpdatedState(onFinish)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                LearningEffect.Finished -> currentOnFinish()
            }
        }
    }
    LearningScreen(state = state, onEvent = viewModel::onEvent, modifier = modifier)
}

/**
 * P09 Pierwszy tydzień (SPEC §5.2): learning banner, moments are marked manually meanwhile, "Przejdź do aplikacji".
 * Without a watch (or without sensor data) one more line says where to turn them on later.
 */
@Composable
internal fun LearningScreen(
    state: LearningUiState,
    onEvent: (LearningEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val content = state as? LearningUiState.Content
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_learning_title),
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_learning_go_to_app),
                onClick = { onEvent(LearningEvent.Finish) },
                enabled = content != null,
                loading = content?.finishing == true,
                fullWidth = true,
            )
        },
    ) {
        if (content != null) {
            ThelpyBanner(
                text =
                    pluralStringResource(
                        R.plurals.onboarding_learning_banner,
                        content.learningDays,
                        content.learningDays,
                    ),
                tone = BannerTone.Learning,
            )
            Text(
                text = stringResource(R.string.onboarding_learning_manual),
                style = ThelpyTheme.typography.body,
                color = colors.textPrimary,
            )
            Text(
                text = stringResource(R.string.onboarding_learning_after),
                style = ThelpyTheme.typography.body,
                color = colors.textSecondary,
            )
            if (!content.watchReady) {
                ThelpyBanner(text = stringResource(R.string.onboarding_learning_no_watch), tone = BannerTone.Neutral)
            }
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun LearningScreenPreview() {
    ThelpyTheme {
        LearningScreen(state = LearningUiState.Content(learningDays = 7, watchReady = true), onEvent = {})
    }
}
