package pl.thelpy.feature.moments.survey

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.moments.R
import pl.thelpy.feature.moments.common.ArousalValenceSliders

/** Arousal field test: wires [SurveyViewModel] to [SurveyScreen]; [onClose] leaves the survey (pops back). */
@Composable
internal fun SurveyRoute(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SurveyViewModel = hiltViewModel(),
) {
    SecureScreen() // The survey is private, like P16 (SPEC §12): FLAG_SECURE.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                SurveyEffect.Close -> close()
            }
        }
    }
    SurveyScreen(state = state, onEvent = viewModel::onEvent, modifier = modifier)
}

/**
 * The random survey (arousal field test): the title, a short line that says there are no wrong answers, the two
 * sliders, "Zapisz" and "Nie teraz". Stateless.
 */
@Composable
internal fun SurveyScreen(
    state: SurveyUiState,
    onEvent: (SurveyEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        when (state) {
            SurveyUiState.Loading -> {
                Unit
            }

            SurveyUiState.NotFound -> {
                EmptyState(
                    title = stringResource(R.string.survey_not_found_title),
                    actionLabel = stringResource(R.string.survey_back),
                    onAction = { onEvent(SurveyEvent.Close) },
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            is SurveyUiState.Content -> {
                SurveyContent(state = state, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun SurveyContent(
    state: SurveyUiState.Content,
    onEvent: (SurveyEvent) -> Unit,
) {
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xl),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            Text(
                text = stringResource(R.string.survey_title),
                style = ThelpyTheme.typography.title,
                color = ThelpyTheme.colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.survey_body),
                style = ThelpyTheme.typography.body,
                color = ThelpyTheme.colors.textSecondary,
            )
        }
        ArousalValenceSliders(
            arousal = state.arousal,
            valence = state.valence,
            onArousal = { onEvent(SurveyEvent.ArousalChanged(it)) },
            onValence = { onEvent(SurveyEvent.ValenceChanged(it)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.saving,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
            ThelpyButton(
                text = stringResource(R.string.survey_save),
                onClick = { onEvent(SurveyEvent.Save) },
                enabled = state.canSave,
                loading = state.saving,
                fullWidth = true,
            )
            ThelpyButton(
                text = stringResource(R.string.survey_later),
                onClick = { onEvent(SurveyEvent.Close) },
                variant = ThelpyButtonVariant.Text,
                enabled = !state.saving,
                fullWidth = true,
            )
        }
    }
}

internal object SurveyPreviewData {
    val empty: SurveyUiState.Content = SurveyUiState.Content(arousal = null, valence = null, alreadyAnswered = false)

    /** Answered before: the stored positions are shown and can be changed. */
    val answered: SurveyUiState.Content =
        SurveyUiState.Content(arousal = 35, valence = 72, alreadyAnswered = true)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SurveyEmptyPreview() {
    ThelpyTheme {
        SurveyScreen(state = SurveyPreviewData.empty, onEvent = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SurveyAnsweredPreview() {
    ThelpyTheme {
        SurveyScreen(state = SurveyPreviewData.answered, onEvent = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SurveyNotFoundPreview() {
    ThelpyTheme {
        SurveyScreen(state = SurveyUiState.NotFound, onEvent = {})
    }
}
