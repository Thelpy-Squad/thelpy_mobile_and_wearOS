package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Where a moment came from. */
public enum class MomentCardSource { Watch, Manual }

/** Moment status shown on the card. */
public enum class MomentCardStatus {
    /** Not described yet: accent dot. */
    ToDescribe,

    /** Described. */
    Described,

    /** Described and taken to the session. */
    ForSession,
}

/**
 * C10 moment card (SPEC §4): time, source (watch / manual), status tag (an `accent` dot marks "to describe"), an
 * optional compact [TensionChart] of [series], the [note] and [feelings]. Never shows HR/HRV numbers.
 * Clickable as a whole when [onClick] is set.
 */
@Composable
public fun MomentCard(
    time: String,
    source: MomentCardSource,
    status: MomentCardStatus,
    modifier: Modifier = Modifier,
    series: List<Float>? = null,
    note: String? = null,
    feelings: List<String> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    val colors = ThelpyTheme.colors
    ContentCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Column(
            modifier = Modifier.padding(ThelpyTheme.spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (status == MomentCardStatus.ToDescribe) {
                    val accent = colors.accent
                    Canvas(modifier = Modifier.size(AccentDotSize)) { drawCircle(accent) }
                }
                Text(text = time, style = ThelpyTheme.typography.titleSmall, color = colors.textPrimary)
                MomentSourceLabel(source = source)
                MomentStatusTag(status = status)
            }
            if (!series.isNullOrEmpty()) {
                TensionChart(series = series, markerIndex = series.size / 2, showAxis = false, timeLabel = time)
            }
            if (note != null) {
                Text(
                    text = note,
                    style = ThelpyTheme.typography.body,
                    color = colors.textPrimary,
                    maxLines = NOTE_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (feelings.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
                ) {
                    feelings.forEach { feeling -> StatusTag(text = feeling, contentColor = colors.textSecondary) }
                }
            }
        }
    }
}

@Composable
private fun MomentSourceLabel(source: MomentCardSource) {
    val color = ThelpyTheme.colors.textSecondary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
    ) {
        Icon(
            imageVector = if (source == MomentCardSource.Watch) ThelpyIcons.Watch else ThelpyIcons.Manual,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(SourceIconSize),
        )
        Text(
            text =
                stringResource(
                    if (source ==
                        MomentCardSource.Watch
                    ) {
                        R.string.ds_moment_source_watch
                    } else {
                        R.string.ds_moment_source_manual
                    },
                ),
            style = ThelpyTheme.typography.bodySmall,
            color = color,
        )
    }
}

@Composable
private fun MomentStatusTag(status: MomentCardStatus) {
    val colors = ThelpyTheme.colors
    when (status) {
        MomentCardStatus.ToDescribe -> {
            StatusTag(text = stringResource(R.string.ds_moment_status_to_describe))
        }

        MomentCardStatus.Described -> {
            StatusTag(text = stringResource(R.string.ds_moment_status_described), contentColor = colors.textSecondary)
        }

        MomentCardStatus.ForSession -> {
            StatusTag(
                text = stringResource(R.string.ds_moment_status_for_session),
                icon = ThelpyIcons.Check,
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            )
        }
    }
}

private const val NOTE_MAX_LINES = 3
private val AccentDotSize = 8.dp
private val SourceIconSize = 18.dp

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun MomentCardPreview() {
    ThelpyPreviewBackdrop {
        MomentCard(
            time = "08:47",
            source = MomentCardSource.Watch,
            status = MomentCardStatus.ToDescribe,
            series = SampleTensionSeries,
        )
        MomentCard(
            time = "09:12",
            source = MomentCardSource.Watch,
            status = MomentCardStatus.ForSession,
            note = "Telefon od szefa",
            feelings = listOf("niepokój", "złość"),
        )
    }
}
