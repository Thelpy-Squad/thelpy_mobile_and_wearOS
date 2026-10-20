package pl.thelpy.feature.onboarding.beforeyoustart

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold

/**
 * P02 route. The only state is the "Rozumiem" checkbox, a UI-only flag kept across configuration changes and process
 * death with `rememberSaveable` (no ViewModel: nothing to load or store).
 */
@Composable
internal fun BeforeYouStartScreenRoute(
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var understood by rememberSaveable { mutableStateOf(false) }
    BeforeYouStartScreen(
        understood = understood,
        onUnderstoodChange = { understood = it },
        onBack = onBack,
        onOpenHelp = onOpenHelp,
        onNext = onNext,
        modifier = modifier,
    )
}

/**
 * P02 Zanim zaczniesz (SPEC §5.2): the app is not monitored and not an emergency service, crisis numbers, link to Help
 * (P28), "Rozumiem" checkbox; "Dalej" is enabled only once it is checked.
 */
@Composable
internal fun BeforeYouStartScreen(
    understood: Boolean,
    onUnderstoodChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    OnboardingScaffold(
        modifier = modifier,
        title = stringResource(R.string.onboarding_before_title),
        onBack = onBack,
        bottomBar = {
            ThelpyButton(
                text = stringResource(R.string.onboarding_action_next),
                onClick = onNext,
                enabled = understood,
                fullWidth = true,
            )
        },
    ) {
        Text(
            text = stringResource(R.string.onboarding_before_intro),
            style = ThelpyTheme.typography.body,
            color = colors.textPrimary,
        )
        ThelpyBanner(text = stringResource(R.string.onboarding_before_not_monitored), tone = BannerTone.Neutral)
        Text(
            text = stringResource(R.string.onboarding_before_crisis),
            style = ThelpyTheme.typography.titleSmall,
            color = colors.textPrimary,
        )
        ThelpyButton(
            text = stringResource(R.string.onboarding_before_helplines),
            onClick = onOpenHelp,
            variant = ThelpyButtonVariant.Text,
            icon = ThelpyIcons.Help,
        )
        UnderstoodCheckbox(checked = understood, onCheckedChange = onUnderstoodChange)
    }
}

@Composable
private fun UnderstoodCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = ThelpyTheme.sizes.minTouchTarget)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row is the toggle (whole row is the touch target); the checkbox only draws the state.
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors =
                CheckboxDefaults.colors(
                    checkedColor = colors.primary,
                    uncheckedColor = colors.outlineStrong,
                    checkmarkColor = colors.onPrimary,
                ),
        )
        Text(
            text = stringResource(R.string.onboarding_before_understood),
            style = ThelpyTheme.typography.body,
            color = colors.textPrimary,
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun BeforeYouStartScreenPreview() {
    ThelpyTheme {
        BeforeYouStartScreen(understood = true, onUnderstoodChange = {}, onBack = {}, onOpenHelp = {}, onNext = {})
    }
}
