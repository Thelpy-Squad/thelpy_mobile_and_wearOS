package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C17 bottom sheet (SPEC §4): Material [ModalBottomSheet] with Thelpy tokens — `surface` container, 24 dp top
 * corners, `scrim` token, `outlineStrong` drag handle — fully expanded (no half state). Layout of the sheet body is
 * [ThelpyBottomSheetContent]. Show it by composing it; hide it by removing it in [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun ThelpyBottomSheet(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThelpyTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = ThelpyTheme.shapes.bottomSheet,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.outlineStrong) },
    ) {
        ThelpyBottomSheetContent(title = title, subtitle = subtitle, actions = actions, content = content)
    }
}

/**
 * Body of [ThelpyBottomSheet]: [title], optional [subtitle], scrollable [content] and [actions] (stacked, full width)
 * at the bottom. Public so screens can be previewed and screenshot-tested without a modal window.
 */
@Composable
public fun ThelpyBottomSheetContent(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThelpyTheme.colors
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = ThelpyTheme.spacing.screenHorizontal,
                    end = ThelpyTheme.spacing.screenHorizontal,
                    bottom = ThelpyTheme.spacing.xl,
                ),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.l),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
            Text(
                text = title,
                style = ThelpyTheme.typography.title,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(text = subtitle, style = ThelpyTheme.typography.body, color = colors.textSecondary)
            }
        }
        content()
        if (actions != null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
                content = actions,
            )
        }
    }
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun ThelpyBottomSheetContentPreview() {
    ThelpyPreviewBackdrop {
        ThelpyBottomSheetContent(
            title = "Dziś sesja o 17:00",
            subtitle = "Co zrobić z notesem?",
            actions = {
                ThelpyButton(
                    text = "Otworzę na sesji",
                    onClick = {},
                    variant = ThelpyButtonVariant.Tonal,
                    fullWidth = true,
                )
            },
        ) {
            ThelpyBanner(
                text = "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.",
                tone = BannerTone.Privacy,
            )
        }
    }
}
