package pl.thelpy.feature.notes

import pl.thelpy.core.model.NoteItemKind
import pl.thelpy.core.model.NoteShareMode
import java.time.LocalDate
import java.time.LocalTime

/** Sub-tabs of P24 (SPEC §5.2): Notatka and Archiwum with the NOTES widget, Momenty with MOMENTS. */
public enum class NotesTab { NOTE, MOMENTS, ARCHIVE }

/** P24 Notes. */
internal sealed interface NotesUiState {
    data object Loading : NotesUiState

    /**
     * @property tabs visible sub-tabs in display order (never empty).
     * @property sections note sections of the active cycle in config order, with the patient's (draft) text.
     * @property readOnly therapy ended (P32): the note can be read, not edited.
     */
    data class Content(
        /** The active cycle, `null` for a moment while the first one is created. */
        val cycleId: String?,
        val tabs: List<NotesTab>,
        val selectedTab: NotesTab,
        val sections: List<NoteSectionUi>,
        val archive: List<ArchivedCycleUi>,
        val today: LocalDate,
        val readOnly: Boolean = false,
        /** Today is a session day and the session has not started yet (T-052). */
        val sessionDay: SessionDayUi? = null,
        /** P25 is open. */
        val sessionSheet: SessionSheetUi? = null,
    ) : NotesUiState
}

/** The session of today, before it starts, and what the patient chose for the note ([shareMode]). */
internal data class SessionDayUi(
    val sessionId: String,
    val startsAt: LocalTime,
    val shareMode: NoteShareMode,
)

/** P25 Dzień sesji; [sharing] while `PUT shared-note` runs. */
internal data class SessionSheetUi(
    val startsAt: LocalTime,
    val sharing: Boolean = false,
    /** `false` while the backend cannot receive a shared note (D-096): the "show in session view" option is hidden. */
    val sharingAvailable: Boolean = true,
)

/**
 * One section of the note. [title] is `null` for a default section the config does not name (the UI shows the
 * default title for [key]); [items] are the "Weź na sesję" items, shown in the "O czym chcę porozmawiać" section.
 */
internal data class NoteSectionUi(
    val key: String,
    val title: String?,
    val text: String,
    val custom: Boolean,
    val items: List<NoteItemUi> = emptyList(),
)

/**
 * A "Weź na sesję" item as the patient sees it. For a moment the local details ([momentDate], [momentTime],
 * [momentDescription]) come from the moment on the phone; only [label] is ever shared.
 */
internal data class NoteItemUi(
    val id: String,
    val kind: NoteItemKind,
    val label: String,
    val momentDate: LocalDate? = null,
    val momentTime: LocalTime? = null,
    val momentDescription: String? = null,
)

/** An archived cycle in the Archiwum sub-tab; [sessionDate] is the day the cycle ended (its session). */
internal data class ArchivedCycleUi(
    val id: String,
    val sessionDate: LocalDate,
)

internal sealed interface NotesEvent {
    /** The screen became visible: re-check the cycle against the session calendar. */
    data object Opened : NotesEvent

    /** The screen is hidden: save pending edits now instead of after the debounce. */
    data object Hidden : NotesEvent

    data class TabSelected(
        val tab: NotesTab,
    ) : NotesEvent

    /** Typing in a section; [title] is the shown title (stored and, if shared, sent with the text). */
    data class SectionChanged(
        val key: String,
        val title: String,
        val text: String,
    ) : NotesEvent

    /** Opens P25 again from the session-day card. */
    data object OpenSessionSheet : NotesEvent

    /** P25 closed without a choice; it is not shown again for this session. */
    data object DismissSessionSheet : NotesEvent

    /**
     * A P25 choice: [NoteShareMode.SHARED] sends the note ("Pokaż w widoku sesji"), [NoteShareMode.AT_SESSION] and
     * [NoteShareMode.PRIVATE] only store the choice.
     */
    data class SessionChoice(
        val mode: NoteShareMode,
    ) : NotesEvent
}

internal sealed interface NotesEffect {
    /** The note is in the session view. */
    data object Shared : NotesEffect

    /** `409 NOT_SESSION_DAY`: the server does not see a session today. */
    data object ShareNotSessionDay : NotesEffect

    /** Offline or a server error; P25 stays open to try again. */
    data object ShareFailed : NotesEffect
}
