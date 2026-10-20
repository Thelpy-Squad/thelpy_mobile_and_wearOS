package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Feeling chip of SPEC §4 C06: outlined pill (`outlineStrong`) on `surface`; [selected] = primaryContainer with a
 * check icon, so the state is not shown by color alone. Checkbox semantics; height ≥ 40 dp (touch target 48 dp),
 * grows with the font scale.
 */
@Composable
public fun EmotionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.full
    val content =
        when {
            !enabled -> colors.textSecondary
            selected -> colors.onPrimaryContainer
            else -> colors.textPrimary
        }
    val border =
        when {
            selected -> colors.primaryContainer
            enabled -> colors.outlineStrong
            else -> colors.outline
        }
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = ThelpyTheme.sizes.chipHeight)
                .clip(shape)
                .background(if (selected) colors.primaryContainer else colors.surface)
                .border(ThelpyTheme.sizes.border, border, shape)
                .toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
                .padding(
                    start = if (selected) ThelpyTheme.spacing.m else ThelpyTheme.spacing.l,
                    end = ThelpyTheme.spacing.l,
                    top = ThelpyTheme.spacing.s,
                    bottom = ThelpyTheme.spacing.s,
                ),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Icon(
                imageVector = ThelpyIcons.Check,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(CHECK_SIZE),
            )
        }
        Text(text = label, style = ThelpyTheme.typography.label, color = content)
    }
}

private val CHECK_SIZE = 18.dp

/** C06 states. */
@Composable
internal fun EmotionChipShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("Default") { EmotionChip(label = "Spokój", selected = false, onClick = {}) }
        ShowcaseItem("Selected") { EmotionChip(label = "Spokój", selected = true, onClick = {}) }
        ShowcaseItem("Disabled") { EmotionChip(label = "Spokój", selected = false, onClick = {}, enabled = false) }
        ShowcaseItem("Selected, disabled") {
            EmotionChip(label = "Spokój", selected = true, onClick = {}, enabled = false)
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun EmotionChipPreview() {
    ThelpyTheme { EmotionChipShowcase() }
}
