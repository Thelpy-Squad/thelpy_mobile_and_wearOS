package pl.thelpy.feature.notes

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyBottomSheet
import pl.thelpy.core.designsystem.component.ThelpyBottomSheetContent
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.NoteShareMode
import java.time.LocalTime

// Session day (T-052): the card on the Notatka sub-tab and the P25 sheet.

/** "Dziś sesja o 17:00" with the current choice for the note and a button that opens P25 again. */
@Composable
internal fun SessionDayCard(
    day: SessionDayUi,
    onOpenSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.medium
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface, shape)
                .border(ThelpyTheme.sizes.border, colors.outline, shape)
                .padding(ThelpyTheme.spacing.cardPadding),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
        ) {
            Icon(imageVector = ThelpyIcons.Session, contentDescription = null, tint = colors.primary)
            Text(
                text = stringResource(R.string.notes_session_card_title, formatTime(day.startsAt)),
                style = ThelpyTheme.typography.titleSmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        Text(
            text = stringResource(day.shareMode.statusRes()),
            style = ThelpyTheme.typography.body,
            color = colors.textSecondary,
        )
        ThelpyButton(
            text =
                stringResource(
                    if (day.shareMode ==
                        NoteShareMode.NONE
                    ) {
                        R.string.notes_session_choose
                    } else {
                        R.string.notes_session_change
                    },
                ),
            onClick = onOpenSheet,
            variant = ThelpyButtonVariant.Tonal,
            fullWidth = true,
        )
    }
}

private fun NoteShareMode.statusRes(): Int =
    when (this) {
        NoteShareMode.NONE -> R.string.notes_session_status_none
        NoteShareMode.SHARED -> R.string.notes_session_status_shared
        NoteShareMode.AT_SESSION -> R.string.notes_session_status_at_session
        NoteShareMode.PRIVATE -> R.string.notes_session_status_private
    }

/** P25 Dzień sesji as a modal sheet. */
@Composable
internal fun SessionDaySheet(
    sheet: SessionSheetUi,
    onChoose: (NoteShareMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThelpyBottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.notes_session_sheet_title, formatTime(sheet.startsAt)),
        modifier = modifier,
        actions = { SessionDayActions(sheet = sheet, onChoose = onChoose) },
    ) {
        SessionDayPrivacy(sharingAvailable = sheet.sharingAvailable)
    }
}

/** The body of P25 without the modal window (screenshots, previews). */
@Composable
internal fun SessionDaySheetContent(
    sheet: SessionSheetUi,
    onChoose: (NoteShareMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThelpyBottomSheetContent(
        title = stringResource(R.string.notes_session_sheet_title, formatTime(sheet.startsAt)),
        modifier = modifier,
        actions = { SessionDayActions(sheet = sheet, onChoose = onChoose) },
    ) {
        SessionDayPrivacy(sharingAvailable = sheet.sharingAvailable)
    }
}

@Composable
private fun SessionDayPrivacy(
    sharingAvailable: Boolean,
    modifier: Modifier = Modifier,
) {
    ThelpyBanner(
        text =
            stringResource(
                if (sharingAvailable) {
                    R.string.notes_session_sheet_privacy
                } else {
                    R.string.notes_session_sheet_privacy_local
                },
            ),
        tone = BannerTone.Privacy,
        modifier = modifier,
    )
}

/** Without sharing (D-096) "at session" becomes the main action. */
@Composable
private fun SessionDayActions(
    sheet: SessionSheetUi,
    onChoose: (NoteShareMode) -> Unit,
) {
    val sharing = sheet.sharing
    if (sheet.sharingAvailable) {
        ThelpyButton(
            text = stringResource(R.string.notes_session_share),
            onClick = { onChoose(NoteShareMode.SHARED) },
            loading = sharing,
            fullWidth = true,
        )
    }
    ThelpyButton(
        text = stringResource(R.string.notes_session_at_session),
        onClick = { onChoose(NoteShareMode.AT_SESSION) },
        variant = if (sheet.sharingAvailable) ThelpyButtonVariant.Tonal else ThelpyButtonVariant.Filled,
        enabled = !sharing,
        fullWidth = true,
    )
    ThelpyButton(
        text = stringResource(R.string.notes_session_private),
        onClick = { onChoose(NoteShareMode.PRIVATE) },
        variant = ThelpyButtonVariant.Text,
        enabled = !sharing,
        fullWidth = true,
    )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SessionDaySheetPreview() {
    ThelpyTheme {
        SessionDaySheetContent(sheet = SessionSheetUi(startsAt = LocalTime.of(17, 0)), onChoose = {})
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun SessionDayCardPreview() {
    ThelpyTheme {
        SessionDayCard(
            day = SessionDayUi("session-1", LocalTime.of(17, 0), NoteShareMode.SHARED),
            onOpenSheet = {},
        )
    }
}
