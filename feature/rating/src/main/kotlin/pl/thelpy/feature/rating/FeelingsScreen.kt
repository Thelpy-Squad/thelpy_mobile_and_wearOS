package pl.thelpy.feature.rating

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmotionGroup
import pl.thelpy.core.designsystem.component.EmotionGroupLayout
import pl.thelpy.core.designsystem.component.EmotionSection
import pl.thelpy.core.designsystem.component.EmotionTone
import pl.thelpy.core.designsystem.component.SecureScreen
import pl.thelpy.core.designsystem.component.StepDots
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Feelings

/** P11 bound to the flow's [viewModel]. */
@Composable
internal fun FeelingsRoute(
    viewModel: RatingViewModel,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SecureScreen() // P11 is private: FLAG_SECURE (SPEC §12, T-072).
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    FeelingsScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onNext = onNext,
        onBack = onBack,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
    )
}

/** P11 Ocena — uczucia: step 1/2, "Co było dziś obecne?", feelings (SPEC §9.3), "Dalej" once ≥ 1 is selected. */
@Composable
internal fun FeelingsScreen(
    state: RatingUiState,
    onEvent: (RatingEvent) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onHelp: () -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    layout: EmotionGroupLayout = DefaultFeelingsLayout,
) {
    val content = state as? RatingUiState.Content
    RatingStepScaffold(
        title = stringResource(R.string.rating_title_feelings),
        onBack = onBack,
        onHelp = onHelp,
        onProfile = onProfile,
        modifier = modifier,
        bottom = {
            ThelpyButton(
                text = stringResource(R.string.rating_action_next),
                onClick = onNext,
                enabled = content?.canContinue == true,
                fullWidth = true,
            )
        },
    ) {
        StepDots(count = RATING_STEPS, current = 0)
        if (content?.readOnly == true) {
            ThelpyBanner(text = stringResource(R.string.rating_therapy_ended), tone = BannerTone.Neutral)
        }
        Text(
            text = stringResource(R.string.rating_question_feelings),
            style = ThelpyTheme.typography.headline,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (content != null) {
            val labelled = content.feelingRows.flatten().associateWith { key -> feelingLabel(key) }
            val keyByLabel = labelled.entries.associate { (key, label) -> label to key }
            EmotionGroup(
                sections = feelingSections(content.feelingRows) { key -> labelled.getValue(key) },
                selected = content.visibleSelection.mapTo(mutableSetOf()) { feelingLabel(it) },
                onToggle = { label -> keyByLabel[label]?.let { onEvent(RatingEvent.ToggleFeeling(it)) } },
                layout = layout,
            )
        }
    }
}

/** Pleasant rows, then difficult rows, as two toned sections (D-095); rows of one tone keep their order. */
internal fun feelingSections(
    rows: List<List<String>>,
    label: (String) -> String,
): List<EmotionSection> =
    listOf(EmotionTone.Pleasant, EmotionTone.Difficult).mapNotNull { tone ->
        val toneRows =
            rows.filter { row ->
                row.isNotEmpty() &&
                    Feelings.isPleasant(row.first()) == (tone == EmotionTone.Pleasant)
            }
        toneRows.takeIf { it.isNotEmpty() }?.let { EmotionSection(tone, it.map { row -> row.map(label) }) }
    }

/** The flow has two input steps (P11, P12). */
internal const val RATING_STEPS: Int = 2

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun FeelingsScreenPreview() {
    ThelpyTheme {
        FeelingsScreen(
            state = RatingPreviewData.content(feelings = RatingPreviewData.threeFeelings),
            onEvent = {},
            onNext = {},
            onBack = {},
            onHelp = {},
            onProfile = {},
        )
    }
}
