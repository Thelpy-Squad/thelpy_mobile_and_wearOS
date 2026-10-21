package pl.thelpy.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/**
 * C12 homework task row (SPEC §4): round check toggle (checkbox semantics, 48 dp target), [title], recurrence and
 * reminder line, a neutral "Czeka" tag for [TaskItemState.Waiting]. The row opens the task when [onOpen] is set.
 * [toggleEnabled] = false keeps the check visible but not actionable (read-only after the therapy ended), so TalkBack
 * does not offer a toggle that does nothing.
 */
@Composable
public fun TaskItem(
    title: String,
    recurrenceLabel: String,
    state: TaskItemState,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    reminderLabel: String? = null,
    onOpen: (() -> Unit)? = null,
    toggleEnabled: Boolean = true,
) {
    val colors = ThelpyTheme.colors
    ContentCard(modifier = modifier.fillMaxWidth(), onClick = onOpen) {
        Row(
            modifier =
                Modifier.padding(
                    start = ThelpyTheme.spacing.xs,
                    end = ThelpyTheme.spacing.cardPadding,
                    top = ThelpyTheme.spacing.s,
                    bottom = ThelpyTheme.spacing.s,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
        ) {
            TaskToggle(
                checked = state == TaskItemState.Done,
                title = title,
                enabled = toggleEnabled,
                onToggle = onToggle,
            )
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(vertical = ThelpyTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs),
            ) {
                Text(text = title, style = ThelpyTheme.typography.body, color = colors.textPrimary)
                Text(
                    text = listOfNotNull(recurrenceLabel, reminderLabel).joinToString(separator = " · "),
                    style = ThelpyTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
                if (state == TaskItemState.Waiting) {
                    StatusTag(text = stringResource(R.string.ds_task_waiting_tag))
                }
            }
        }
    }
}

@Composable
private fun TaskToggle(
    checked: Boolean,
    title: String,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ThelpyTheme.colors
    val stateText = stringResource(if (checked) R.string.ds_task_state_done else R.string.ds_task_state_todo)
    Box(
        modifier =
            Modifier
                .size(ThelpyTheme.sizes.minTouchTarget)
                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics {
                    contentDescription = title
                    stateDescription = stateText
                },
        contentAlignment = Alignment.Center,
    ) {
        val circle = Modifier.size(CheckCircleSize)
        if (checked) {
            Box(
                modifier = circle.background(colors.primary, ThelpyTheme.shapes.full),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ThelpyIcons.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(CheckIconSize),
                )
            }
        } else {
            Box(modifier = circle.border(CheckBorderWidth, colors.outlineStrong, ThelpyTheme.shapes.full))
        }
    }
}

private val CheckCircleSize = 28.dp
private val CheckIconSize = 20.dp
private val CheckBorderWidth = 2.dp

/** State of a homework [TaskItem]. */
public enum class TaskItemState {
    /** To do today. */
    Todo,

    /** Done today. */
    Done,

    /** Overdue: shown as "Czeka", never red. */
    Waiting,
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun TaskItemPreview() {
    ThelpyPreviewBackdrop {
        TaskItem(
            title = "Oddech 4-7-8",
            recurrenceLabel = "Codziennie",
            reminderLabel = "21:00",
            state = TaskItemState.Todo,
            onToggle = {},
        )
        TaskItem(
            title = "Spacer bez telefonu",
            recurrenceLabel = "pn, śr, pt",
            state = TaskItemState.Done,
            onToggle = {},
        )
        TaskItem(
            title = "Zapisz jedną sytuację, w której udało się powiedzieć „nie”",
            recurrenceLabel = "Do czwartku",
            state = TaskItemState.Waiting,
            onToggle = {},
        )
    }
}
