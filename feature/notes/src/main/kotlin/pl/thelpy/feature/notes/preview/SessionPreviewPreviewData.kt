package pl.thelpy.feature.notes.preview

import pl.thelpy.core.data.repository.SharedNotePayload
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.NoteItem
import pl.thelpy.core.model.NoteSectionText
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.model.TaskCompletion
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Persona P-27 states of P27 (previous session Thursday 26 February, next Thursday 5 March at 17:00). */
internal object SessionPreviewPreviewData {
    private val previousSessionDay = LocalDate.of(2026, 2, 26)
    private val sessionDate = LocalDate.of(2026, 3, 5)
    private val monday = LocalDate.of(2026, 3, 2)
    private val tuesday = LocalDate.of(2026, 3, 3)

    private val buckets =
        listOf(
            MomentBucket(monday, PartOfDay.MORNING, MomentSource.WATCH, 1),
            MomentBucket(tuesday, PartOfDay.MORNING, MomentSource.WATCH, 2),
            MomentBucket(tuesday, PartOfDay.AFTERNOON, MomentSource.MANUAL, 1),
            MomentBucket(tuesday, PartOfDay.AFTERNOON, MomentSource.WATCH, 1),
        )

    private val tasks =
        listOf(
            PreviewTaskUi(
                taskId = "task-1",
                title = "Oddech 4-7-8",
                completions =
                    listOf(
                        TaskCompletion("c-1", "task-1", monday, null),
                        TaskCompletion("c-2", "task-1", tuesday, "Po drugiej rundzie było spokojniej."),
                    ),
            ),
            PreviewTaskUi(
                taskId = "task-2",
                title = "Zapisz jedną sytuację, w której udało się powiedzieć „nie”",
                completions = emptyList(),
            ),
        )

    val beforeSessionDay: SessionPreviewUiState.Content =
        SessionPreviewUiState.Content(
            today = tuesday,
            schedule = PreviewSchedule.Upcoming(sessionDate, LocalTime.of(17, 0)),
            from = previousSessionDay,
            to = tuesday,
            moments = PreviewMoments.Sent(buckets),
            tasks = tasks,
            note = PreviewNote.NotShared(NoteShareMode.NONE),
        )

    private val addedAt = Instant.parse("2026-03-03T18:00:00Z")

    val sessionDay: SessionPreviewUiState.Content =
        beforeSessionDay.copy(
            today = sessionDate,
            schedule = PreviewSchedule.Today(LocalTime.of(17, 0)),
            to = sessionDate,
            moments = PreviewMoments.Sent(buckets.take(1)),
            tasks = tasks.take(1),
            note =
                PreviewNote.Shared(
                    SharedNotePayload(
                        cycleId = "cycle-1",
                        sections =
                            listOf(
                                NoteSectionText(
                                    "week",
                                    "Co się wydarzyło w tym tygodniu",
                                    "Dużo pracy, mało snu. W sobotę spacer z siostrą.",
                                    addedAt,
                                ),
                            ),
                        items =
                            listOf(
                                NoteItem("item-1", momentId = "m-1", feeling = null, "Moment z 3 marca", addedAt),
                                NoteItem("item-2", momentId = null, feeling = "unease", "Niepokój", addedAt),
                            ),
                    ),
                ),
        )

    /** P27 while the backend has no shared-note endpoint (D-096). */
    val beforeSessionDayLocal: SessionPreviewUiState.Content =
        beforeSessionDay.copy(note = PreviewNote.NotShared(NoteShareMode.NONE, sharingAvailable = false))

    val countersOff: SessionPreviewUiState.Content =
        beforeSessionDay.copy(moments = PreviewMoments.NotSent, note = PreviewNote.NotShared(NoteShareMode.PRIVATE))

    val noSession: SessionPreviewUiState.Content =
        beforeSessionDay.copy(
            schedule = PreviewSchedule.None,
            moments = PreviewMoments.Sent(emptyList()),
            tasks = emptyList(),
        )

    /** Therapy ended mid-cycle (T-054). */
    val therapyEnded: SessionPreviewUiState.Content = noSession.copy(schedule = PreviewSchedule.Ended)
}
