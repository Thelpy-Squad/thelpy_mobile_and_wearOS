package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Feelings picker of SPEC §4 C07: [EmotionChip]s for the [sections] (labels must be unique across them), [selected]
 * labels checked, [onToggle] gets the tapped label. Shows the counter "Wybrano: n" (announced politely when it
 * changes) and a heading per toned section. [EmotionGroupLayout.Rows] scrolls each section's rows horizontally
 * together; [EmotionGroupLayout.Wrap] wraps each section.
 */
@Composable
public fun EmotionGroup(
    sections: List<EmotionSection>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
    layout: EmotionGroupLayout = EmotionGroupLayout.Rows,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        val count = sections.sumOf { section -> section.rows.sumOf { row -> row.count { it in selected } } }
        Text(
            text = pluralStringResource(R.plurals.ds_selected_count, count, count),
            style = ThelpyTheme.typography.label,
            color = ThelpyTheme.colors.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        sections.forEach { section ->
            EmotionSectionContent(section = section, selected = selected, onToggle = onToggle, layout = layout)
        }
    }
}

@Composable
private fun EmotionSectionContent(
    section: EmotionSection,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    layout: EmotionGroupLayout,
) {
    val spacing = ThelpyTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        section.tone?.let { tone ->
            Text(
                text = stringResource(tone.titleRes()),
                style = ThelpyTheme.typography.label,
                color = ThelpyTheme.colors.textSecondary,
                modifier = Modifier.semantics { heading() },
            )
        }
        val chip: @Composable (String) -> Unit = { label ->
            EmotionChip(
                label = label,
                selected = label in selected,
                onClick = { onToggle(label) },
                tone = section.tone,
            )
        }
        when (layout) {
            EmotionGroupLayout.Rows -> {
                Column(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    section.rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) { row.forEach { chip(it) } }
                    }
                }
            }

            EmotionGroupLayout.Wrap -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    section.rows.flatten().forEach { chip(it) }
                }
            }
        }
    }
}

private fun EmotionTone.titleRes(): Int =
    when (this) {
        EmotionTone.Pleasant -> R.string.ds_feelings_pleasant
        EmotionTone.Difficult -> R.string.ds_feelings_difficult
    }

/** Sample sections in the shape of SPEC §9.3 (the real list lives in `:core:model`). */
internal val SampleFeelingSections: List<EmotionSection> =
    listOf(
        EmotionSection(
            EmotionTone.Pleasant,
            listOf(
                listOf("Radość", "Spokój", "Ulga", "Wdzięczność", "Ciekawość"),
                listOf("Energia", "Pewność siebie", "Duma", "Bliskość", "Nadzieja"),
            ),
        ),
        EmotionSection(
            EmotionTone.Difficult,
            listOf(
                listOf("Niepokój", "Lęk", "Złość", "Frustracja", "Przytłoczenie"),
                listOf("Smutek", "Samotność", "Wstyd", "Poczucie winy", "Zmęczenie"),
            ),
        ),
    )

/** C07 in both layouts, with nothing and with three feelings selected. */
@Composable
internal fun EmotionGroupShowcase(modifier: Modifier = Modifier) {
    val three = setOf("Spokój", "Smutek", "Niepokój")
    ShowcaseColumn(modifier) {
        ShowcaseItem("Rows, none") {
            EmotionGroup(sections = SampleFeelingSections, selected = emptySet(), onToggle = {})
        }
        ShowcaseItem("Rows, 3 selected") {
            EmotionGroup(sections = SampleFeelingSections, selected = three, onToggle = {})
        }
        ShowcaseItem("Wrap, 3 selected") {
            EmotionGroup(
                sections = SampleFeelingSections,
                selected = three,
                onToggle = {},
                layout = EmotionGroupLayout.Wrap,
            )
        }
    }
}

@Preview(name = "light", heightDp = 1600)
@Preview(name = "dark", heightDp = 1600, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", heightDp = 1600, fontScale = 2f)
@Composable
private fun EmotionGroupPreview() {
    ThelpyTheme { EmotionGroupShowcase() }
}
