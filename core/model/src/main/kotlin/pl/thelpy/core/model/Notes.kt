package pl.thelpy.core.model

import java.time.Instant

/*
 * Private notes (SPEC §7.1, §7.3). Local only; the patient may explicitly share sections and items of the active
 * cycle on session day (`PUT /patient/sessions/{sessionId}/shared-note`).
 */

/** How the note of a cycle is handled on session day (P25). */
public enum class NoteShareMode {
    /** Not decided yet. */
    NONE,

    /** Sent to the therapist (`shared-note`). */
    SHARED,

    /** The patient talks about it at the session; nothing is sent. */
    AT_SESSION,

    /** Stays private; nothing is sent. */
    PRIVATE,
}

/** One notes cycle: from the start of one session to the start of the next one. */
public data class NoteCycle(
    val id: String,
    /** The session that ends this cycle (the one the note is prepared for), `null` when none is scheduled. */
    val sessionId: String?,
    val startedAt: Instant,
    /** `null` for the active cycle; archived cycles are read-only. */
    val archivedAt: Instant?,
    val shareMode: NoteShareMode,
    val sharedAt: Instant?,
) {
    val isActive: Boolean get() = archivedAt == null
}

/** Text the patient wrote in a note section ([key] from `NoteSectionDef.key`). */
public data class NoteSectionText(
    val key: String,
    val title: String,
    val text: String,
    val updatedAt: Instant,
)

/** A "Weź na sesję" item: a moment ([momentId]) or a feeling ([feeling], a key from [Feelings]). */
public data class NoteItem(
    val id: String,
    val momentId: String?,
    val feeling: String?,
    /** What the patient sees and what is shared, e.g. "Wt 09:12 · Telefon od szefa". */
    val label: String,
    val addedAt: Instant,
) {
    val kind: NoteItemKind get() = if (momentId != null) NoteItemKind.MOMENT else NoteItemKind.FEELING
}

public enum class NoteItemKind { MOMENT, FEELING }

/** A cycle with its content. */
public data class Note(
    val cycle: NoteCycle,
    val sections: List<NoteSectionText>,
    val items: List<NoteItem>,
)
