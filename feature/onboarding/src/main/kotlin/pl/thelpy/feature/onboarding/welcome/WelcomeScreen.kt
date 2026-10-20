package pl.thelpy.feature.onboarding.welcome

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.LeafIllustration
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.onboarding.R
import pl.thelpy.feature.onboarding.ui.OnboardingScaffold

/** P01 Powitanie (SPEC §5.2): wordmark, tagline, illustration, "Zaczynamy". Static, so it has no ViewModel. */
@Composable
internal fun WelcomeScreen(
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    OnboardingScaffold(
        modifier = modifier,
        centerContent = true,
        bottomBar = {
            ThelpyButton(text = stringResource(R.string.onboarding_welcome_start), onClick = onStart, fullWidth = true)
        },
    ) {
        LeafIllustration(
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = ThelpyTheme.spacing.xl),
        )
        Text(
            text = stringResource(R.string.onboarding_welcome_wordmark),
            modifier = Modifier.fillMaxWidth().semantics { heading() },
            style = ThelpyTheme.typography.display,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.onboarding_welcome_tagline),
            modifier = Modifier.fillMaxWidth(),
            style = ThelpyTheme.typography.body,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun WelcomeScreenPreview() {
    ThelpyTheme { WelcomeScreen(onStart = {}) }
}
