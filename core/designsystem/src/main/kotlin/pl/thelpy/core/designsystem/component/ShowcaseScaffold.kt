package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Developer-only page for component showcases (previews, Roborazzi baselines, later the T-017 catalog): screen
 * background, screen margins and a gap between [ShowcaseItem]s. Not patient UI, so labels are not translated.
 */
@Composable
internal fun ShowcaseColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .background(ThelpyTheme.colors.background)
                .padding(horizontal = ThelpyTheme.spacing.screenHorizontal, vertical = ThelpyTheme.spacing.l),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.l),
        content = content,
    )
}

/** One labelled state inside a [ShowcaseColumn]. */
@Composable
internal fun ShowcaseItem(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
        Text(text = label, style = ThelpyTheme.typography.caption, color = ThelpyTheme.colors.textSecondary)
        content()
    }
}

/**
 * One state of a component for showcases: [name] is the Roborazzi baseline name (`<name>_{light,dark,font2x}.png`),
 * [label] the caption in the catalog. Fixture persona P-27 data only.
 */
internal class ShowcaseSample(
    val name: String,
    val label: String,
    val content: @Composable () -> Unit,
)

/** Every sample of one component, labelled, on a [ShowcaseColumn] (catalog page, T-017). */
@Composable
internal fun SamplesShowcase(
    samples: List<ShowcaseSample>,
    modifier: Modifier = Modifier,
) {
    ShowcaseColumn(modifier) {
        samples.forEach { sample -> ShowcaseItem(sample.label) { sample.content() } }
    }
}
