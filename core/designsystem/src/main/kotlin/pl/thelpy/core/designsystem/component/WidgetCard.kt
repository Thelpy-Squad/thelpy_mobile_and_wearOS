package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C05 widget card (SPEC §4): icon badge, [title], optional [meta] line, a state tag for [WidgetCardState.Done] /
 * [WidgetCardState.Learning], optional [content] and an optional tonal action ([actionLabel] → [onAction]).
 * Done replaces the icon with a calm check and says "Zrobione" — no rewards, no streaks.
 */
@Composable
public fun WidgetCard(
    icon: ImageVector,
    title: String,
    state: WidgetCardState,
    modifier: Modifier = Modifier,
    meta: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = ThelpyTheme.colors
    ContentCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(ThelpyTheme.spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        ) {
            // Title and meta are one stop and a heading, so TalkBack users can jump between the cards.
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
            ) {
                if (state == WidgetCardState.Done) {
                    IconBadge(icon = ThelpyIcons.Check, containerColor = colors.primary, iconColor = colors.onPrimary)
                } else {
                    IconBadge(icon = icon)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = ThelpyTheme.typography.titleSmall, color = colors.textPrimary)
                    if (meta != null) {
                        Text(text = meta, style = ThelpyTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }
            when (state) {
                WidgetCardState.Done -> {
                    StatusTag(
                        text = stringResource(R.string.ds_widget_card_done),
                        icon = ThelpyIcons.Check,
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    )
                }

                WidgetCardState.Learning -> {
                    StatusTag(text = stringResource(R.string.ds_widget_card_learning), icon = ThelpyIcons.Learning)
                }

                WidgetCardState.Empty, WidgetCardState.InProgress -> {
                    Unit
                }
            }
            content?.invoke(this)
            if (actionLabel != null) {
                ThelpyButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = ThelpyButtonVariant.Tonal,
                    size = ThelpyButtonSize.Small,
                )
            }
        }
    }
}

/** State of a [WidgetCard] on the Today screen. */
public enum class WidgetCardState {
    /** Nothing recorded yet today. */
    Empty,

    /** Something recorded, more possible. */
    InProgress,

    /** Done for today: a calm check, no rewards. */
    Done,

    /** Learning period of the watch (first week). */
    Learning,
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun WidgetCardPreview() {
    ThelpyPreviewBackdrop {
        WidgetCard(
            icon = ThelpyIcons.Learning,
            title = "Samopoczucie",
            meta = "Jeszcze bez oceny na dziś",
            state = WidgetCardState.Empty,
            actionLabel = "Oceń dzień",
        )
        WidgetCard(
            icon = ThelpyIcons.Learning,
            title = "Samopoczucie",
            meta = "Ocena zapisana o 21:10",
            state = WidgetCardState.Done,
        )
    }
}
