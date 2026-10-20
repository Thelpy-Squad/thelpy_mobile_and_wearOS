package pl.thelpy.feature.onboarding.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Layout shared by P01–P05: an optional top bar without Help/Profile (SPEC §4 C02: those come after onboarding),
 * scrollable [content] (survives font scale 2) and a [bottomBar] with the screen's actions that stays above the
 * navigation bar and the keyboard. [centerContent] centers short content vertically (P01).
 */
@Composable
internal fun OnboardingScaffold(
    modifier: Modifier = Modifier,
    title: String? = null,
    onBack: (() -> Unit)? = null,
    centerContent: Boolean = false,
    bottomBar: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = ThelpyTheme.spacing
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(ThelpyTheme.colors.background)
                .imePadding(),
    ) {
        if (title != null) {
            ThelpyTopBar(title = title, onBack = onBack, showHelp = false, showProfile = false)
        } else {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
        }
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val viewportHeight = maxHeight
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = viewportHeight)
                            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
                    verticalArrangement =
                        if (centerContent) {
                            Arrangement.spacedBy(spacing.l, Alignment.CenterVertically)
                        } else {
                            Arrangement.spacedBy(spacing.l)
                        },
                    content = content,
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.s),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = bottomBar,
        )
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun OnboardingScaffoldPreview() {
    ThelpyTheme {
        OnboardingScaffold(
            title = "Zanim zaczniesz",
            onBack = {},
            bottomBar = { ThelpyButton(text = "Dalej", onClick = {}, fullWidth = true) },
        ) {
            Text(text = "Treść ekranu", style = ThelpyTheme.typography.body, color = ThelpyTheme.colors.textPrimary)
        }
    }
}
