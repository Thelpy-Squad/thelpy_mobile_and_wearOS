package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.designsystem.theme.rememberReducedMotion

/**
 * Step indicator of SPEC §4 C24: [count] dots in `outlineStrong`; the [current] step (0-based) is a wide `primary`
 * pill (shape, not only color). Read by screen readers as "Krok 1 z 2". The width change animates unless reduced
 * motion is on.
 */
@Composable
public fun StepDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    require(count > 0) { "count must be positive: $count" }
    require(current in 0 until count) { "current $current not in 0 until $count" }
    val description = stringResource(R.string.ds_step_dots, current + 1, count)
    val reducedMotion = rememberReducedMotion()
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val active = index == current
            val width by animateDpAsState(
                targetValue = if (active) ACTIVE_WIDTH else DOT_SIZE,
                animationSpec = if (reducedMotion) snap() else tween(TRANSITION_MS, easing = FastOutSlowInEasing),
                label = "stepDotWidth",
            )
            Box(
                modifier =
                    Modifier
                        .size(width = width, height = DOT_SIZE)
                        .background(
                            color = if (active) ThelpyTheme.colors.primary else ThelpyTheme.colors.outlineStrong,
                            shape = ThelpyTheme.shapes.full,
                        ),
            )
        }
    }
}

private val DOT_SIZE = 8.dp
private val ACTIVE_WIDTH = 24.dp
private const val TRANSITION_MS = 250

/** C24 for two-step (rating) and four-step flows. */
@Composable
internal fun StepDotsShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("1 / 2") { StepDots(count = 2, current = 0) }
        ShowcaseItem("2 / 2") { StepDots(count = 2, current = 1) }
        ShowcaseItem("3 / 4") { StepDots(count = 4, current = 2) }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun StepDotsPreview() {
    ThelpyTheme { StepDotsShowcase() }
}
