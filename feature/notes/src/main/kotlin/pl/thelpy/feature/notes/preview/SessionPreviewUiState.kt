package pl.thelpy.feature.notes.preview

import pl.thelpy.core.data.repository.SharedNotePayload
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.model.TaskCompletion
import java.time.LocalDate
import java.time.LocalTime

/** P27 Co zobaczy terapeuta. */
internal sealed interface SessionPreviewUiState {
    data object Loading : SessionPreviewUiState

    /**
     * Exactly what the server gets for the current cycle ([from]..[to]), built from the same data as the uploads.
     * A part is `null` when its widget is off (the app records nothing of that kind).
     */
    data class Content(
        val today: LocalDate,
        val schedule: PreviewSchedule,
        val from: LocalDate,
        val to: LocalDate,
        val moments: PreviewMoments?,
        val tasks: List<PreviewTaskUi>?,
        val note: PreviewNote?,
    ) : SessionPreviewUiState
}

/** When the therapist sees it: SPEC §5.2 P27 "before session day" / "on session day". */
internal sealed interface PreviewSchedule {
    /** No session in the config (none scheduled yet, or cancelled). */
    data object None : PreviewSchedule

    /** Therapy ended (P32): no session is coming, whatever the config lists (T-054). */
    data object Ended : PreviewSchedule

    data class Upcoming(
        val date: LocalDate,
        val time: LocalTime,
    ) : PreviewSchedule

    data class Today(
        val time: LocalTime,
    ) : PreviewSchedule
}

internal sealed interface PreviewMoments {
    /** Without the "Liczniki momentów na serwerze" consent no counts leave the phone. */
    data object NotSent : PreviewMoments

    /**
     * The non-zero bucket rows of `PUT /patient/moment-stats` for the period (date × part of day × source × count, no
     * timestamps or descriptions).
     */
    data class Sent(
        val buckets: List<MomentBucket>,
    ) : PreviewMoments {
        /** [buckets] by day (oldest first), each day by part of day in the order of the day (night last). */
        val days: List<PreviewDayUi>
            get() =
                buckets
                    .groupBy { it.date }
                    .toSortedMap()
                    .map { (date, rows) ->
                        PreviewDayUi(
                            date = date,
                            parts =
                                rows
                                    .groupBy { it.partOfDay }
                                    .toSortedMap(compareBy { DAY_ORDER.indexOf(it) })
                                    .map { (part, partRows) ->
                                        PreviewPartUi(
                                            partOfDay = part,
                                            watch =
                                                partRows
                                                    .filter {
                                                        it.source == MomentSource.WATCH
                                                    }.sumOf { it.count },
                                            manual =
                                                partRows.filter { it.source == MomentSource.MANUAL }.sumOf { it.count },
                                        )
                                    },
                        )
                    }
    }
}

private val DAY_ORDER =
    listOf(PartOfDay.MORNING, PartOfDay.MIDDAY, PartOfDay.AFTERNOON, PartOfDay.EVENING, PartOfDay.NIGHT)

internal data class PreviewDayUi(
    val date: LocalDate,
    val parts: List<PreviewPartUi>,
)

internal data class PreviewPartUi(
    val partOfDay: PartOfDay,
    val watch: Int,
    val manual: Int,
) {
    val total: Int get() = watch + manual
}

/** A task and its completions in the period (id, date and note are what `POST completions` sends). */
internal data class PreviewTaskUi(
    val taskId: String,
    /** `null` for a completion of a task the config no longer lists. */
    val title: String?,
    val completions: List<TaskCompletion>,
)

internal sealed interface PreviewNote {
    /**
     * The note stays on the phone ([mode] is the session-day choice, [NoteShareMode.NONE] before it).
     * [sharingAvailable] is `false` while the backend has no shared-note endpoint (D-096).
     */
    data class NotShared(
        val mode: NoteShareMode,
        val sharingAvailable: Boolean = true,
    ) : PreviewNote

    /** "Pokaż w widoku sesji" was chosen: exactly the payload of `PUT shared-note`. */
    data class Shared(
        val payload: SharedNotePayload,
    ) : PreviewNote
}
