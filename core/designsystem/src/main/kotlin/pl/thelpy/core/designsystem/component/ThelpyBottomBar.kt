package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Bottom navigation of SPEC §4 C03 on `surface` with a 1 dp `outline` top border. The tab with id [selected] gets a
 * primaryContainer pill behind its icon and the primary text color; tabs have the Tab role and are a selectable group.
 * No badges. Which tabs exist (3–5 from config) is decided by the caller.
 */
@Composable
public fun ThelpyBottomBar(
    items: List<NavItem>,
    selected: String,
    onSelect: (NavItem) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.navigationBars,
) {
    Column(modifier = modifier.fillMaxWidth().background(ThelpyTheme.colors.surface)) {
        HorizontalDivider(thickness = ThelpyTheme.sizes.border, color = ThelpyTheme.colors.outline)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(windowInsets)
                    .padding(horizontal = ThelpyTheme.spacing.s)
                    .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        ) {
            items.forEach { item ->
                BottomBarTab(
                    item = item,
                    selected = item.id == selected,
                    onClick = { onSelect(item) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BottomBarTab(
    item: NavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Column(
        modifier =
            modifier
                .heightIn(min = TAB_MIN_HEIGHT)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .padding(vertical = ThelpyTheme.spacing.m),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs, Alignment.CenterVertically),
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = PILL_WIDTH, height = PILL_HEIGHT)
                    .background(
                        color = if (selected) colors.primaryContainer else colors.surface,
                        shape = ThelpyTheme.shapes.full,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = if (selected) colors.onPrimaryContainer else colors.textSecondary,
            )
        }
        Text(
            text = item.label,
            style = ThelpyTheme.typography.label,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            textAlign = TextAlign.Center,
            // One line: with large text and five tabs a wrapped label would break mid-word; TalkBack reads it whole.
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private val TAB_MIN_HEIGHT = 80.dp
private val PILL_WIDTH = 64.dp
private val PILL_HEIGHT = 32.dp

/** C03 with three and five tabs. */
@Composable
internal fun ThelpyBottomBarShowcase(modifier: Modifier = Modifier) {
    val three =
        listOf(
            NavItem("today", "Dziś", ThelpyIcons.Today),
            NavItem("notes", "Notes", ThelpyIcons.Notes),
            NavItem("therapy", "Terapia", ThelpyIcons.Therapy),
        )
    val five =
        three +
            listOf(
                NavItem("insight", "Wgląd", ThelpyIcons.Learning),
                NavItem("exercises", "Ćwiczenia", ThelpyIcons.Moment),
            )
    val noInsets = WindowInsets(0)
    ShowcaseColumn(modifier) {
        ShowcaseItem("3 tabs, first selected") {
            ThelpyBottomBar(items = three, selected = "today", onSelect = {}, windowInsets = noInsets)
        }
        ShowcaseItem("3 tabs, last selected") {
            ThelpyBottomBar(items = three, selected = "therapy", onSelect = {}, windowInsets = noInsets)
        }
        ShowcaseItem("5 tabs") {
            ThelpyBottomBar(items = five, selected = "notes", onSelect = {}, windowInsets = noInsets)
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyBottomBarPreview() {
    ThelpyTheme { ThelpyBottomBarShowcase() }
}
