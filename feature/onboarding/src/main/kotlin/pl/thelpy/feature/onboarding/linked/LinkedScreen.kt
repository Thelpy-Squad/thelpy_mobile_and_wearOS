package pl.thelpy.feature.onboarding.linked

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.WidgetType
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold
import pl.thelpy.feature.onboarding.ui.announced

/** Test tag of one widget row of P05 (UI test: four widgets for persona P-27). */
internal const val LINKED_WIDGET_ROW_TAG: String = "onboarding_linked_widget"

/** P05 route: [onNext] continues the onboarding with the setup (P06). */
@Composable
internal fun LinkedScreenRoute(
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LinkedViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LinkedScreen(state = state, onEvent = viewModel::onEvent, onNext = onNext, modifier = modifier)
}

/**
 * P05 Połączono (SPEC §5.2): "Połączono z: {therapist}", enabled widgets with one-line descriptions, a pointer to the
 * Profile, "Dalej". No back navigation: the phone is linked.
 */
@Composable
internal fun LinkedScreen(
    state: LinkedUiState,
    onEvent: (LinkedEvent) -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    OnboardingScaffold(
        modifier = modifier,
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_action_next),
                onClick = onNext,
                loading = state is LinkedUiState.Loading,
                fullWidth = true,
            )
        },
    ) {
        Text(
            text =
                when (state) {
                    is LinkedUiState.Content -> stringResource(R.string.onboarding_linked_heading, state.therapistName)
                    LinkedUiState.Loading, LinkedUiState.Error -> stringResource(R.string.onboarding_linked_title)
                },
            modifier = Modifier.semantics { heading() },
            style = ThelpyTheme.typography.headline,
            color = colors.textPrimary,
        )
        when (state) {
            LinkedUiState.Loading -> {
                Unit
            }

            LinkedUiState.Error -> {
                EmptyState(
                    title = stringResource(R.string.onboarding_linked_error_title),
                    body = stringResource(R.string.onboarding_error_network),
                    actionLabel = stringResource(R.string.onboarding_linked_retry),
                    onAction = { onEvent(LinkedEvent.Retry) },
                    modifier = Modifier.announced(),
                )
            }

            is LinkedUiState.Content -> {
                if (state.widgets.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.onboarding_linked_intro),
                        style = ThelpyTheme.typography.body,
                        color = colors.textSecondary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap)) {
                        state.widgets.forEach { widget -> WidgetRow(widget) }
                    }
                }
                Text(
                    text = stringResource(R.string.onboarding_linked_profile_hint),
                    style = ThelpyTheme.typography.body,
                    color = colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun WidgetRow(
    widget: WidgetType,
    modifier: Modifier = Modifier,
) {
    val description = widget.description() ?: return
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.medium
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag(LINKED_WIDGET_ROW_TAG)
                .semantics(mergeDescendants = true) {}
                .background(colors.surface, shape)
                .border(ThelpyTheme.sizes.border, colors.outline, shape)
                .padding(ThelpyTheme.spacing.cardPadding),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier =
                Modifier
                    .size(ThelpyTheme.sizes.buttonHeightSmall)
                    .background(colors.primaryContainer, ThelpyTheme.shapes.full),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = description.icon, contentDescription = null, tint = colors.onPrimaryContainer)
        }
        Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
            Text(
                text = stringResource(description.title),
                style = ThelpyTheme.typography.titleSmall,
                color = colors.textPrimary,
            )
            Text(
                text = stringResource(description.body),
                style = ThelpyTheme.typography.body,
                color = colors.textSecondary,
            )
        }
    }
}

private class WidgetDescription(
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
)

private fun WidgetType.description(): WidgetDescription? =
    when (this) {
        WidgetType.MOMENTS -> {
            WidgetDescription(
                ThelpyIcons.Moment,
                R.string.onboarding_widget_moments_title,
                R.string.onboarding_widget_moments_body,
            )
        }

        WidgetType.WELLBEING_RATING -> {
            WidgetDescription(
                ThelpyIcons.Today,
                R.string.onboarding_widget_rating_title,
                R.string.onboarding_widget_rating_body,
            )
        }

        WidgetType.HOMEWORK -> {
            WidgetDescription(
                ThelpyIcons.Therapy,
                R.string.onboarding_widget_homework_title,
                R.string.onboarding_widget_homework_body,
            )
        }

        WidgetType.NOTES -> {
            WidgetDescription(
                ThelpyIcons.Notes,
                R.string.onboarding_widget_notes_title,
                R.string.onboarding_widget_notes_body,
            )
        }

        WidgetType.INSIGHT, WidgetType.EXERCISES, WidgetType.QUESTIONNAIRES, WidgetType.UNKNOWN -> {
            null
        }
    }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun LinkedScreenPreview() {
    ThelpyTheme {
        LinkedScreen(
            state =
                LinkedUiState.Content(
                    therapistName = "Marta Wiśniewska",
                    widgets = DescribedWidgets.toList(),
                ),
            onEvent = {},
            onNext = {},
        )
    }
}
