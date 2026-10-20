package pl.thelpy.app.navigation

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.NavItem
import pl.thelpy.core.designsystem.component.ThelpyBottomBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Screen content above the bottom bar (C03). The bar is shown only on a tab root ([selected] not `null`) and only
 * with at least [MIN_TABS_FOR_BOTTOM_BAR] tabs; it then takes the navigation bar inset, so the content does not pad
 * for it again.
 */
@Composable
internal fun AppScaffold(
    tabs: List<TopLevelTab>,
    selected: TopLevelTab?,
    onSelect: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val barTab = selected?.takeIf { tabs.size >= MIN_TABS_FOR_BOTTOM_BAR }
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (barTab != null) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier),
        ) {
            content()
        }
        if (barTab != null) {
            ThelpyBottomBar(
                items = tabs.map { NavItem(id = it.name, label = stringResource(it.labelRes), icon = it.icon) },
                selected = barTab.name,
                onSelect = { item -> onSelect(TopLevelTab.valueOf(item.id)) },
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun AppScaffoldPreview() {
    ThelpyTheme {
        AppScaffold(tabs = TopLevelTab.entries, selected = TopLevelTab.TODAY, onSelect = {}) {}
    }
}
