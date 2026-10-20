package pl.thelpy.app.debug.catalog

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.catalog.CatalogEntry
import pl.thelpy.core.designsystem.catalog.CatalogSection
import pl.thelpy.core.designsystem.catalog.ThelpyCatalog
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme

internal const val CATALOG_LIST_TAG = "catalog_list"

/** Design system catalog (T-017): every [ThelpyCatalog] entry grouped by section; a tap opens its page. */
@Composable
internal fun CatalogScreen(
    onOpenEntry: (CatalogEntry) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    entries: List<CatalogEntry> = ThelpyCatalog.entries,
) {
    val spacing = ThelpyTheme.spacing
    val insets = WindowInsets.navigationBars.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.debug_catalog_title),
            onBack = onBack,
            showHelp = false,
            showProfile = false,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag(CATALOG_LIST_TAG),
            contentPadding =
                PaddingValues(
                    start = spacing.screenHorizontal + insets.calculateStartPadding(layoutDirection),
                    end = spacing.screenHorizontal + insets.calculateEndPadding(layoutDirection),
                    top = spacing.s,
                    bottom = spacing.xl + insets.calculateBottomPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(spacing.s),
        ) {
            entries.groupBy { it.section }.forEach { (section, sectionEntries) ->
                item(key = section.name) {
                    Text(
                        text = stringResource(section.titleRes()),
                        modifier = Modifier.padding(top = spacing.l, bottom = spacing.xs).semantics { heading() },
                        style = ThelpyTheme.typography.titleSmall,
                        color = ThelpyTheme.colors.textSecondary,
                    )
                }
                items(sectionEntries, key = { it.id }) { entry ->
                    CatalogRow(
                        title = entry.name,
                        caption = entry.specId ?: stringResource(R.string.debug_catalog_tokens_caption),
                        onClick = { onOpenEntry(entry) },
                    )
                }
            }
        }
    }
}

/** Tappable card row of the debug menu and the catalog: [title] with a [caption] below. */
@Composable
internal fun CatalogRow(
    title: String,
    caption: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = ThelpyTheme.sizes.buttonHeight),
        shape = ThelpyTheme.shapes.medium,
        color = ThelpyTheme.colors.surface,
        contentColor = ThelpyTheme.colors.textPrimary,
        border = BorderStroke(ThelpyTheme.sizes.border, ThelpyTheme.colors.outline),
    ) {
        Column(
            modifier =
                Modifier.padding(horizontal = ThelpyTheme.spacing.l, vertical = ThelpyTheme.spacing.m),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        ) {
            Text(text = title, style = ThelpyTheme.typography.titleSmall, color = ThelpyTheme.colors.textPrimary)
            Text(text = caption, style = ThelpyTheme.typography.caption, color = ThelpyTheme.colors.textSecondary)
        }
    }
}

private fun CatalogSection.titleRes(): Int =
    when (this) {
        CatalogSection.Tokens -> R.string.debug_catalog_section_tokens
        CatalogSection.Actions -> R.string.debug_catalog_section_actions
        CatalogSection.Input -> R.string.debug_catalog_section_input
        CatalogSection.Content -> R.string.debug_catalog_section_content
        CatalogSection.DataViz -> R.string.debug_catalog_section_dataviz
    }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun CatalogScreenPreview() {
    ThelpyTheme { CatalogScreen(onOpenEntry = {}, onBack = {}) }
}
