package pl.thelpy.app.debug

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.app.R
import pl.thelpy.app.debug.catalog.CatalogRow
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Placeholder debug menu (T-017): only the link to the design system catalog; T-028 adds the real controls. */
@Composable
internal fun DebugMenuScreen(
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.debug_menu_title),
            large = true,
            showHelp = false,
            showProfile = false,
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(WindowInsets.navigationBars.asPaddingValues())
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
            verticalArrangement = Arrangement.spacedBy(spacing.cardGap),
        ) {
            ThelpyBanner(text = stringResource(R.string.debug_menu_placeholder))
            CatalogRow(
                title = stringResource(R.string.debug_menu_catalog),
                caption = stringResource(R.string.debug_menu_catalog_caption),
                onClick = onOpenCatalog,
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DebugMenuScreenPreview() {
    ThelpyTheme { DebugMenuScreen(onOpenCatalog = {}) }
}
