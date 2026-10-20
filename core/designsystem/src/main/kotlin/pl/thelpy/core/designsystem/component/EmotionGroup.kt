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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Feelings picker of SPEC §4 C07: [EmotionChip]s for [rows] (labels must be unique), [selected] labels checked,
 * [onToggle] gets the tapped label. Shows the counter "Wybrano: n" (announced politely when it changes).
 */
@Composable
public fun EmotionGroup(
    rows: List<List<String>>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
    layout: EmotionGroupLayout = EmotionGroupLayout.Rows,
) {
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        val count = rows.sumOf { row -> row.count { it in selected } }
        Text(
            text = pluralStringResource(R.plurals.ds_selected_count, count, count),
            style = ThelpyTheme.typography.label,
            color = ThelpyTheme.colors.textSecondary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        when (layout) {
            EmotionGroupLayout.Rows -> {
                Column(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                            row.forEach { label ->
                                EmotionChip(label = label, selected = label in selected, onClick = { onToggle(label) })
                            }
                        }
                    }
                }
            }

            EmotionGroupLayout.Wrap -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    rows.flatten().forEach { label ->
                        EmotionChip(label = label, selected = label in selected, onClick = { onToggle(label) })
                    }
                }
            }
        }
    }
}

/** Sample rows in the shape of SPEC §9.3 (the real list lives in `:core:model`). */
internal val SampleFeelingRows: List<List<String>> =
    listOf(
        listOf("Spokój", "Radość", "Ulga", "Wdzięczność", "Ciekawość"),
        listOf("Zmęczenie", "Smutek", "Samotność", "Obojętność", "Wstyd"),
        listOf("Niepokój", "Lęk", "Złość", "Frustracja", "Przytłoczenie"),
    )

/** C07 in both layouts, with nothing and with three feelings selected. */
@Composable
internal fun EmotionGroupShowcase(modifier: Modifier = Modifier) {
    val three = setOf("Spokój", "Zmęczenie", "Niepokój")
    ShowcaseColumn(modifier) {
        ShowcaseItem("Rows, none") { EmotionGroup(rows = SampleFeelingRows, selected = emptySet(), onToggle = {}) }
        ShowcaseItem("Rows, 3 selected") { EmotionGroup(rows = SampleFeelingRows, selected = three, onToggle = {}) }
        ShowcaseItem("Wrap, 3 selected") {
            EmotionGroup(
                rows = SampleFeelingRows,
                selected = three,
                onToggle = {},
                layout = EmotionGroupLayout.Wrap,
            )
        }
    }
}

@Preview(name = "light", heightDp = 1200)
@Preview(name = "dark", heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", heightDp = 1200, fontScale = 2f)
@Composable
private fun EmotionGroupPreview() {
    ThelpyTheme { EmotionGroupShowcase() }
}
