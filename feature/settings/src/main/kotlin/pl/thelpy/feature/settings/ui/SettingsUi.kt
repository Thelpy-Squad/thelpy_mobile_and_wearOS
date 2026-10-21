package pl.thelpy.feature.settings.ui

import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.util.Locale

/**
 * Frame of P29–P31: top bar with back and Help (no Profile icon: these screens are the profile, and P30 is also
 * opened from onboarding, where the profile does not exist yet), scrolling content. [content] is `null` while loading.
 */
@Composable
internal fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
    content: (@Composable ColumnScope.() -> Unit)?,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(title = title, onBack = onBack, showProfile = false, onHelp = onOpenHelp)
        if (content == null) {
            Box(modifier = Modifier.weight(1f))
        } else {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = spacing.screenHorizontal, vertical = spacing.m),
                verticalArrangement = Arrangement.spacedBy(spacing.section),
                content = content,
            )
        }
    }
}

/** A titled group of rows. */
@Composable
internal fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s)) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (description != null) {
            Text(
                text = description,
                style = ThelpyTheme.typography.bodySmall,
                color = ThelpyTheme.colors.textSecondary,
            )
        }
        content()
    }
}

/** The UI is Polish only (CLAUDE.md): plural forms follow Polish rules whatever the device locale (as in Dziś). */
private val POLISH: Locale = Locale.forLanguageTag("pl-PL")

@Composable
internal fun polishPluralStringResource(
    @PluralsRes id: Int,
    count: Int,
    vararg formatArgs: Any,
): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources =
        remember(context, configuration) {
            val polish = Configuration(configuration).apply { setLocale(POLISH) }
            context.createConfigurationContext(polish).resources
        }
    return resources.getQuantityString(id, count, *formatArgs)
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SettingsScaffoldPreview() {
    ThelpyTheme {
        SettingsScaffold(title = "Profil i prywatność", onBack = {}, onOpenHelp = {}) {
            SettingsSection(title = "Zgody", description = "Ty decydujesz, na co się zgadzasz.") {
                Text(text = "Powiadomienia", style = ThelpyTheme.typography.body)
            }
        }
    }
}
