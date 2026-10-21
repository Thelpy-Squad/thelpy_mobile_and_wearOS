package pl.thelpy.feature.rating

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import pl.thelpy.core.designsystem.component.EmotionChip
import pl.thelpy.core.designsystem.component.FaceScale
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.StepDots
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonSize
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** P12 bound to the flow's [viewModel]; [onSaveSuccess] runs once the rating is stored. */
@Composable
internal fun FaceRoute(
    viewModel: RatingViewModel,
    onSaveSuccess: () -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SecureScreen() // P12 is private: FLAG_SECURE (SPEC §12, T-072).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnSaveSuccess by rememberUpdatedState(onSaveSuccess)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effect.collect { effect ->
                when (effect) {
                    RatingEffect.Saved -> {
                        currentOnSaveSuccess()
                    }

                    RatingEffect.SaveFailed -> {
                        snackbarHostState.showSnackbar(
                            resources.getString(R.string.rating_save_failed),
                        )
                    }

                    // P13 handles "Weź na sesję" (it is the visible step when that happens).
                    is RatingEffect.FeelingsTakenToSession -> {
                        Unit
                    }
                }
            }
        }
    }
    FaceScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * P12 Ocena — buźka: step 2/2, the feelings chosen on P11 (tap one to change them, [onBack]), "Jak oceniasz cały
 * dzień?", FaceScale and "Zapisz".
 */
@Composable
internal fun FaceScreen(
    state: RatingUiState,
    onEvent: (RatingEvent) -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState? = null,
) {
    val content = state as? RatingUiState.Content
    val spacing = ThelpyTheme.spacing
    RatingStepScaffold(
        title = stringResource(R.string.rating_title_face),
        onBack = onBack,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        bottom = {
            ThelpyButton(
                text = stringResource(R.string.rating_action_save),
                onClick = { onEvent(RatingEvent.Save) },
                enabled = content?.canSave == true || content?.saving == true,
                loading = content?.saving == true,
                fullWidth = true,
            )
        },
    ) {
        StepDots(count = RATING_STEPS, current = 1)
        if (content != null && content.visibleSelection.isNotEmpty()) {
            val labels = content.visibleSelection.map { feelingLabel(it) }
            val summary = stringResource(R.string.rating_selected_feelings_summary, labels.joinToString(", "))
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
                // TalkBack reads the choice as one line; the chips are not checkboxes here (a tap goes back to P11),
                // "Zmień uczucia" below is the accessible way back.
                Column(
                    modifier = Modifier.clearAndSetSemantics { contentDescription = summary },
                    verticalArrangement = Arrangement.spacedBy(spacing.s),
                ) {
                    Text(
                        text = stringResource(R.string.rating_selected_feelings),
                        style = ThelpyTheme.typography.label,
                        color = ThelpyTheme.colors.textSecondary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.s),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        labels.forEach { label ->
                            EmotionChip(
                                label = label,
                                selected = true,
                                onClick = onBack,
                            )
                        }
                    }
                }
                ThelpyButton(
                    text = stringResource(R.string.rating_edit_feelings),
                    onClick = onBack,
                    variant = ThelpyButtonVariant.Text,
                    size = ThelpyButtonSize.Small,
                )
            }
        }
        Text(
            text = stringResource(R.string.rating_question_face),
            style = ThelpyTheme.typography.headline,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        FaceScale(value = content?.face, onSelect = { onEvent(RatingEvent.SelectFace(it)) })
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun FaceScreenPreview() {
    ThelpyTheme {
        FaceScreen(
            state = RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings, face = 4),
            onEvent = {},
            onBack = {},
            onHelp = {},
            onProfile = {},
        )
    }
}
