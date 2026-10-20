package pl.thelpy.feature.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Archiwum sub-tab of P24: past cycles by session date; the read-only detail is P26 (T-053). */
@Composable
internal fun ArchiveTabContent(
    archive: List<ArchivedCycleUi>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    TabColumn(modifier = modifier) {
        if (archive.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.notes_archive_empty_title),
                body = stringResource(R.string.notes_archive_empty_body),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap)) {
                archive.forEach { cycle ->
                    ArchiveRow(
                        label = stringResource(R.string.notes_archive_cycle, formatDate(cycle.sessionDate)),
                        onClick = { onOpen(cycle.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ArchiveRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.medium
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = ThelpyTheme.sizes.minTouchTarget)
                .background(colors.surface, shape)
                .border(ThelpyTheme.sizes.border, colors.outline, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(ThelpyTheme.spacing.cardPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
    ) {
        Icon(imageVector = ThelpyIcons.Notes, contentDescription = null, tint = colors.textSecondary)
        Text(
            text = label,
            style = ThelpyTheme.typography.body,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}
