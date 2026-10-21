package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C15 session card (SPEC §4): next session date/time, a relative label ("za 3 dni", "dziś") and the session view
 * status — locked until session day ("Widok sesji odblokuje się w dniu sesji"), then "{therapist} widzi dziś widok
 * sesji".
 */
@Composable
public fun SessionCard(
    dateLabel: String,
    timeLabel: String,
    relativeLabel: String,
    viewStatus: SessionViewStatus,
    therapistName: String,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    // Read as one item: "Najbliższa sesja, czwartek…, Marta…, za 3 dni, Widok sesji odblokuje się…".
    ContentCard(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Column(
            modifier = Modifier.padding(ThelpyTheme.spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
            ) {
                IconBadge(icon = ThelpyIcons.Session)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ds_session_card_label),
                        style = ThelpyTheme.typography.caption,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = stringResource(R.string.ds_session_card_date_time, dateLabel, timeLabel),
                        style = ThelpyTheme.typography.titleSmall,
                        color = colors.textPrimary,
                    )
                    Text(text = therapistName, style = ThelpyTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }
            StatusTag(text = relativeLabel)
            SessionViewLine(viewStatus = viewStatus, therapistName = therapistName)
        }
    }
}

@Composable
private fun SessionViewLine(
    viewStatus: SessionViewStatus,
    therapistName: String,
) {
    val colors = ThelpyTheme.colors
    val today = viewStatus == SessionViewStatus.Today
    val contentColor = if (today) colors.onPrimaryContainer else colors.textSecondary
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (today) colors.primaryContainer else colors.surfaceMuted, ThelpyTheme.shapes.small)
                .padding(ThelpyTheme.spacing.m),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (today) ThelpyIcons.Session else ThelpyIcons.Privacy,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(LineIconSize),
        )
        Text(
            text =
                if (today) {
                    stringResource(R.string.ds_session_today, therapistName)
                } else {
                    stringResource(R.string.ds_session_locked)
                },
            style = ThelpyTheme.typography.bodySmall,
            color = contentColor,
        )
    }
}

private val LineIconSize = 20.dp

/** Whether the therapist's session view is available (only on session day). */
public enum class SessionViewStatus { Locked, Today }

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SessionCardPreview() {
    ThelpyPreviewBackdrop {
        SessionCard(
            dateLabel = "czwartek, 5 marca",
            timeLabel = "17:00",
            relativeLabel = "za 3 dni",
            viewStatus = SessionViewStatus.Locked,
            therapistName = "Marta Wiśniewska",
        )
        SessionCard(
            dateLabel = "czwartek, 5 marca",
            timeLabel = "17:00",
            relativeLabel = "dziś",
            viewStatus = SessionViewStatus.Today,
            therapistName = "Marta Wiśniewska",
        )
    }
}
