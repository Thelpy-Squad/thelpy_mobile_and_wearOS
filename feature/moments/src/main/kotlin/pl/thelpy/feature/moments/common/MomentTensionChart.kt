package pl.thelpy.feature.moments.common

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.TensionChart
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.moments.R

/**
 * The tension chart of P16 and P18 with its axis and the moment marker; minutes the pipeline rejected are greyed out
 * and explained in one line under the chart (D-086).
 */
@Composable
internal fun MomentTensionChart(
    tension: MomentTension,
    timeLabel: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
        TensionChart(
            series = tension.values,
            muted = tension.muted,
            markerIndex = TensionSeries.MARKER_INDEX,
            showAxis = true,
            timeLabel = timeLabel,
        )
        if (tension.anyMuted) {
            Text(
                text = stringResource(R.string.moments_tension_muted_hint),
                style = ThelpyTheme.typography.caption,
                color = ThelpyTheme.colors.textSecondary,
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentTensionChartPreview() {
    ThelpyTheme {
        MomentTensionChart(
            tension =
                MomentTension(
                    values = List(TensionSeries.BUCKETS) { 0.3f + it % 5 * 0.1f },
                    muted = List(TensionSeries.BUCKETS) { it > TensionSeries.MARKER_INDEX },
                ),
            timeLabel = "14:32",
        )
    }
}
