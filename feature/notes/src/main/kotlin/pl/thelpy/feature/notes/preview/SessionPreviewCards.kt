package pl.thelpy.feature.notes.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.feature.notes.R
import pl.thelpy.feature.notes.formatDayMonth
import pl.thelpy.feature.notes.formatWeekdayDate
import pl.thelpy.feature.notes.polishPluralStringResource
import java.time.LocalDate
import java.util.Locale

// The three parts of P27: moments, homework, note (T-053).

@Composable
internal fun MomentsCard(
    moments: PreviewMoments,
    today: LocalDate,
) {
    PreviewCard(title = stringResource(R.string.notes_preview_moments_title)) {
        when (moments) {
            PreviewMoments.NotSent -> {
                SecondaryText(stringResource(R.string.notes_preview_moments_not_sent))
            }

            is PreviewMoments.Sent -> {
                SecondaryText(stringResource(R.string.notes_preview_moments_caption))
                val days = moments.days
                if (days.isEmpty()) SecondaryText(stringResource(R.string.notes_preview_moments_none))
                days.forEach { day -> MomentDay(day = day, today = today) }
            }
        }
    }
}

@Composable
private fun MomentDay(
    day: PreviewDayUi,
    today: LocalDate,
) {
    val colors = ThelpyTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
        Text(
            text = formatWeekdayDate(day.date, today).replaceFirstChar { it.titlecase(POLISH) },
            style = ThelpyTheme.typography.label,
            color = colors.textPrimary,
        )
        day.parts.forEach { part ->
            Row(horizontalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m)) {
                Text(
                    text = stringResource(part.partOfDay.labelRes()),
                    style = ThelpyTheme.typography.body,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = polishPluralStringResource(R.plurals.notes_preview_moment_count, part.total, part.total),
                    style = ThelpyTheme.typography.body,
                    color = colors.textPrimary,
                )
            }
            SecondaryText(stringResource(R.string.notes_preview_sources, part.watch, part.manual))
        }
    }
}

private val POLISH: Locale = Locale.forLanguageTag("pl-PL")

private fun PartOfDay.labelRes(): Int =
    when (this) {
        PartOfDay.MORNING -> R.string.notes_part_morning
        PartOfDay.MIDDAY -> R.string.notes_part_midday
        PartOfDay.AFTERNOON -> R.string.notes_part_afternoon
        PartOfDay.EVENING -> R.string.notes_part_evening
        PartOfDay.NIGHT -> R.string.notes_part_night
    }

@Composable
internal fun TasksCard(
    tasks: List<PreviewTaskUi>,
    today: LocalDate,
) {
    val colors = ThelpyTheme.colors
    PreviewCard(title = stringResource(R.string.notes_preview_tasks_title)) {
        if (tasks.isEmpty()) SecondaryText(stringResource(R.string.notes_preview_tasks_none))
        tasks.forEach { task ->
            Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
                Text(
                    text = task.title ?: stringResource(R.string.notes_preview_task_unknown),
                    style = ThelpyTheme.typography.label,
                    color = colors.textPrimary,
                )
                val count = task.completions.size
                SecondaryText(
                    if (count == 0) {
                        stringResource(R.string.notes_preview_task_not_done)
                    } else {
                        polishPluralStringResource(R.plurals.notes_preview_task_done, count, count)
                    },
                )
                task.completions.forEach { completion ->
                    val date = formatDayMonth(completion.date, today)
                    val note = completion.note
                    Text(
                        text =
                            if (note.isNullOrBlank()) {
                                date
                            } else {
                                stringResource(R.string.notes_preview_completion_note, date, note)
                            },
                        style = ThelpyTheme.typography.body,
                        color = colors.textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun NoteCard(note: PreviewNote) {
    val colors = ThelpyTheme.colors
    PreviewCard(title = stringResource(R.string.notes_preview_note_title)) {
        when (note) {
            is PreviewNote.NotShared -> {
                SecondaryText(
                    stringResource(
                        when (note.mode) {
                            NoteShareMode.AT_SESSION -> R.string.notes_preview_note_at_session
                            NoteShareMode.PRIVATE -> R.string.notes_preview_note_private
                            NoteShareMode.NONE, NoteShareMode.SHARED -> note.noneTextRes()
                        },
                    ),
                )
            }

            is PreviewNote.Shared -> {
                SecondaryText(stringResource(R.string.notes_preview_note_shared))
                note.payload.sections.forEach { section ->
                    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
                        Text(text = section.title, style = ThelpyTheme.typography.label, color = colors.textPrimary)
                        Text(text = section.text, style = ThelpyTheme.typography.body, color = colors.textPrimary)
                    }
                }
                if (note.payload.items.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.xs)) {
                        Text(
                            text = stringResource(R.string.notes_preview_note_items),
                            style = ThelpyTheme.typography.label,
                            color = colors.textPrimary,
                        )
                        note.payload.items.forEach { item ->
                            Text(text = item.label, style = ThelpyTheme.typography.body, color = colors.textPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.m),
    ) {
        Text(
            text = title,
            style = ThelpyTheme.typography.titleSmall,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun SecondaryText(text: String) {
    Text(text = text, style = ThelpyTheme.typography.bodySmall, color = ThelpyTheme.colors.textSecondary)
}

/** Before the session-day choice: without a shared-note endpoint (D-096) the text does not mention sharing. */
private fun PreviewNote.NotShared.noneTextRes(): Int =
    if (sharingAvailable) R.string.notes_preview_note_none else R.string.notes_preview_note_local
