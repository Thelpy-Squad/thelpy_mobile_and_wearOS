package pl.thelpy.app.debug.catalog

import android.content.res.Configuration
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.catalog.CatalogEntry
import pl.thelpy.core.designsystem.catalog.ThelpyCatalog
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme

internal const val CATALOG_ENTRY_TAG = "catalog_entry"

/** One catalog page: the [entry]'s showcase (every variant and state) under a top bar with its name. */
@Composable
internal fun CatalogEntryScreen(
    entry: CatalogEntry,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title =
                entry.specId?.let { stringResource(R.string.debug_catalog_entry_title, entry.name, it) } ?: entry.name,
            onBack = onBack,
            showHelp = false,
            showProfile = false,
        )
        val content =
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag(CATALOG_ENTRY_TAG)
        if (entry.scrollsItself) {
            entry.content(content.padding(WindowInsets.navigationBars.asPaddingValues()))
        } else {
            entry.content(
                content
                    .verticalScroll(rememberScrollState())
                    .padding(WindowInsets.navigationBars.asPaddingValues()),
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun CatalogEntryScreenPreview() {
    ThelpyTheme { CatalogEntryScreen(entry = ThelpyCatalog.entries[1], onBack = {}) }
}
