package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * Notebook section of SPEC §4 C13: heading [title] (with an "Od terapeuty" tag when [custom], i.e. defined by the
 * therapist), attached [items] and a muted multi-line field. With [limit], input is cut to that many characters and a
 * "n / limit" counter is shown.
 */
@Composable
public fun NoteSection(
    title: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    items: List<NoteItem> = emptyList(),
    custom: Boolean = false,
    limit: Int? = null,
) {
    val colors = ThelpyTheme.colors
    val spacing = ThelpyTheme.spacing
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.s)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = ThelpyTheme.typography.titleSmall,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            if (custom) TherapistTag()
        }
        items.forEach { item -> NoteItemRow(item) }
        NoteField(title = title, text = text, onTextChange = onTextChange, limit = limit)
        if (limit != null) {
            Text(
                text = stringResource(R.string.ds_note_counter, text.length, limit),
                style = ThelpyTheme.typography.caption,
                color = colors.textSecondary,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

@Composable
private fun NoteField(
    title: String,
    text: String,
    onTextChange: (String) -> Unit,
    limit: Int?,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    val shape = ThelpyTheme.shapes.small
    BasicTextField(
        value = text,
        onValueChange = { onTextChange(if (limit != null) it.take(limit) else it) },
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { contentDescription = title },
        textStyle = ThelpyTheme.typography.body.copy(color = colors.textPrimary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        cursorBrush = SolidColor(colors.primary),
        minLines = FIELD_MIN_LINES,
        decorationBox = { innerTextField ->
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceMuted, shape)
                        .border(ThelpyTheme.sizes.border, colors.outline, shape)
                        .padding(ThelpyTheme.spacing.m),
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ds_note_placeholder),
                        style = ThelpyTheme.typography.body,
                        color = colors.textSecondary,
                    )
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun TherapistTag(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.ds_note_from_therapist),
        style = ThelpyTheme.typography.caption,
        color = ThelpyTheme.colors.onPrimaryContainer,
        modifier =
            modifier
                .background(ThelpyTheme.colors.primaryContainer, ThelpyTheme.shapes.full)
                .padding(horizontal = ThelpyTheme.spacing.s, vertical = ThelpyTheme.spacing.xs),
    )
}

@Composable
private fun NoteItemRow(
    item: NoteItem,
    modifier: Modifier = Modifier,
) {
    val colors = ThelpyTheme.colors
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = ITEM_MIN_HEIGHT)
                .background(colors.surface, ThelpyTheme.shapes.small)
                .border(ThelpyTheme.sizes.border, colors.outline, ThelpyTheme.shapes.small)
                .padding(horizontal = ThelpyTheme.spacing.m, vertical = ThelpyTheme.spacing.s),
        horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = item.icon ?: ThelpyIcons.Moment,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(ITEM_ICON_SIZE),
        )
        Text(text = item.text, style = ThelpyTheme.typography.body, color = colors.textPrimary)
    }
}

private const val FIELD_MIN_LINES = 3
private val ITEM_MIN_HEIGHT = 40.dp
private val ITEM_ICON_SIZE = 20.dp

/** C13 states: empty, written with limit, custom section with items. */
@Composable
internal fun NoteSectionShowcase(modifier: Modifier = Modifier) {
    ShowcaseColumn(modifier) {
        ShowcaseItem("Empty") {
            NoteSection(title = "Co się wydarzyło w tym tygodniu", text = "", onTextChange = {})
        }
        ShowcaseItem("Text, limit") {
            NoteSection(
                title = "Jakie uczucia były obecne",
                text = "Dużo zmęczenia w środę, potem ulga.",
                onTextChange = {},
                limit = 500,
            )
        }
        ShowcaseItem("Items") {
            NoteSection(
                title = "O czym chcę porozmawiać",
                text = "",
                onTextChange = {},
                items = listOf(NoteItem("m1", "Moment z 14:20"), NoteItem("m2", "Moment z 18:05")),
            )
        }
        ShowcaseItem("Custom") {
            NoteSection(title = "Sen w tym tygodniu", text = "", onTextChange = {}, custom = true)
        }
    }
}

@Preview(name = "light", heightDp = 1200)
@Preview(name = "dark", heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", heightDp = 1200, fontScale = 2f)
@Composable
private fun NoteSectionPreview() {
    ThelpyTheme { NoteSectionShowcase() }
}
