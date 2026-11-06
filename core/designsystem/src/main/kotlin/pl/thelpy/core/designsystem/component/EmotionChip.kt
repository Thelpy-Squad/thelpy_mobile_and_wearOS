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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Feeling chip of SPEC §4 C06: outlined pill (`outlineStrong`) on `surface`; [selected] = primaryContainer with a
 * check icon, so the state is not shown by color alone. Checkbox semantics; height ≥ 40 dp (touch target 48 dp),
 * grows with the font scale. A [tone] tints it (D-095): pleasant = `feelingPleasant`, selected `primaryContainer`;
 * difficult = `feelingDifficult`, selected `feelingDifficultSelected` with `textPrimary` (never red).
 */
@Composable
public fun EmotionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: EmotionTone? = null,
) {
    val shape = ThelpyTheme.shapes.full
    val (background, content, border) = chipColors(ThelpyTheme.colors, tone, selected, enabled)
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = ThelpyTheme.sizes.chipHeight)
                .clip(shape)
                .background(background)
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

/** Background, content and border of a chip (D-095 tints by [tone]; selection is also shown by the check icon). */
private fun chipColors(
    colors: ThelpyColors,
    tone: EmotionTone?,
    selected: Boolean,
    enabled: Boolean,
): Triple<Color, Color, Color> {
    val difficult = tone == EmotionTone.Difficult
    val selectedBackground = if (difficult) colors.feelingDifficultSelected else colors.primaryContainer
    val idleBackground =
        when (tone) {
            EmotionTone.Pleasant -> colors.feelingPleasant
            EmotionTone.Difficult -> colors.feelingDifficult
            null -> colors.surface
        }
    val selectedContent = if (difficult) colors.textPrimary else colors.onPrimaryContainer
    val content =
        when {
            !enabled -> colors.textSecondary
            selected -> selectedContent
            else -> colors.textPrimary
        }
    val border =
        when {
            selected -> selectedBackground
            enabled -> colors.outlineStrong
            else -> colors.outline
        }
    return Triple(if (selected) selectedBackground else idleBackground, content, border)
}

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
        ShowcaseItem("Pleasant") { EmotionChip("Radość", selected = false, onClick = {}, tone = EmotionTone.Pleasant) }
        ShowcaseItem("Pleasant, selected") {
            EmotionChip("Radość", selected = true, onClick = {}, tone = EmotionTone.Pleasant)
        }
        ShowcaseItem(
            "Difficult",
        ) { EmotionChip("Smutek", selected = false, onClick = {}, tone = EmotionTone.Difficult) }
        ShowcaseItem("Difficult, selected") {
            EmotionChip("Smutek", selected = true, onClick = {}, tone = EmotionTone.Difficult)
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
