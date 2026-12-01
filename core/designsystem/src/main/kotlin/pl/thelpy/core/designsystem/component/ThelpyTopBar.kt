package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Top bar of SPEC §4 C02 on the screen background (no elevation). Help ([HelpButton]) and Profile are shown on every
 * screen after onboarding; the crisis help screen itself hides them. [large] puts the title in `headline` below the
 * action row, with the Thelpy logo and name top left (tab roots: "Dziś", "Terapia"); otherwise the title sits between
 * back and actions — or also below them from font scale 1.5, so it never gets squeezed. The title is a heading and
 * wraps instead of clipping.
 */
@Composable
public fun ThelpyTopBar(
    title: String,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    onBack: (() -> Unit)? = null,
    showHelp: Boolean = true,
    showProfile: Boolean = true,
    onHelp: () -> Unit = {},
    onProfile: () -> Unit = {},
    windowInsets: WindowInsets = WindowInsets.statusBars,
) {
    val spacing = ThelpyTheme.spacing
    // With large text the actions would squeeze a title between them down to a few letters per line.
    val hasActions = showHelp || showProfile
    val stacked = large || (hasActions && LocalDensity.current.fontScale >= STACKED_FONT_SCALE)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(ThelpyTheme.colors.background)
                .windowInsetsPadding(windowInsets)
                .padding(horizontal = spacing.xs, vertical = spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = ThelpyTheme.sizes.buttonHeight),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) BackButton(onClick = onBack)
            if (large && onBack == null) {
                BrandMark(modifier = Modifier.weight(1f).padding(start = spacing.l))
            } else if (stacked) {
                Spacer(Modifier.weight(1f))
            } else {
                TopBarTitle(
                    title = title,
                    large = false,
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = if (onBack == null) spacing.l else spacing.xs),
                )
            }
            if (showHelp) HelpButton(onClick = onHelp)
            if (showProfile) {
                ProfileButton(onClick = onProfile)
            } else if (showHelp) {
                // Without the profile icon the pill would touch the screen edge; keep the icon's visual inset.
                Spacer(Modifier.width(spacing.m))
            }
        }
        if (stacked) {
            TopBarTitle(
                title = title,
                large = large,
                modifier = Modifier.padding(horizontal = spacing.l, vertical = spacing.s),
            )
        }
    }
}

/** The Thelpy logo with the app name, top left of a tab root's top bar. The logo is decorative; the name is read. */
@Composable
private fun BrandMark(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ds_thelpy_logo),
            contentDescription = null,
            modifier = Modifier.size(ThelpyTheme.sizes.buttonHeightSmall),
        )
        Text(
            text = stringResource(R.string.ds_brand_name),
            style = ThelpyTheme.typography.title,
            color = ThelpyTheme.colors.textPrimary,
        )
    }
}

/** Font scale from which a small top bar with actions puts its title below the action row. */
private const val STACKED_FONT_SCALE = 1.5f

@Composable
private fun TopBarTitle(
    title: String,
    large: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        modifier = modifier.semantics { heading() },
        style = if (large) ThelpyTheme.typography.headline else ThelpyTheme.typography.title,
        color = ThelpyTheme.colors.textPrimary,
    )
}

@Composable
private fun BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier,
        colors = IconButtonDefaults.iconButtonColors(contentColor = ThelpyTheme.colors.textPrimary),
    ) {
        Icon(imageVector = ThelpyIcons.Back, contentDescription = stringResource(R.string.ds_top_bar_back))
    }
}

@Composable
private fun ProfileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier,
        colors = IconButtonDefaults.iconButtonColors(contentColor = ThelpyTheme.colors.textSecondary),
    ) {
        Icon(imageVector = ThelpyIcons.Profile, contentDescription = stringResource(R.string.ds_top_bar_profile))
    }
}

/** C02 forms: tab root (large), sub-screen with back, help screen (back only), onboarding (no actions). */
@Composable
internal fun ThelpyTopBarShowcase(modifier: Modifier = Modifier) {
    val noInsets = WindowInsets(0)
    ShowcaseColumn(modifier) {
        ShowcaseItem("Large") { ThelpyTopBar(title = "Dziś", large = true, windowInsets = noInsets) }
        ShowcaseItem("Back + actions") {
            ThelpyTopBar(title = "Historia samopoczucia", onBack = {}, windowInsets = noInsets)
        }
        ShowcaseItem("Back, no actions") {
            ThelpyTopBar(
                title = "Pomoc w kryzysie",
                onBack = {},
                showHelp = false,
                showProfile = false,
                windowInsets = noInsets,
            )
        }
        ShowcaseItem("Title only") {
            ThelpyTopBar(title = "Zgody", showHelp = false, showProfile = false, windowInsets = noInsets)
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyTopBarPreview() {
    ThelpyTheme { ThelpyTopBarShowcase() }
}
