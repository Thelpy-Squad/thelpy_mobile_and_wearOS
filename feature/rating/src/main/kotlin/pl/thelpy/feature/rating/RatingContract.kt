package pl.thelpy.feature.rating

import pl.thelpy.core.model.Feelings
import java.time.LocalDate

/** State shared by the three steps of the rating flow (P11 feelings → P12 face → P13 saved). */
internal sealed interface RatingUiState {
    data object Loading : RatingUiState

    /**
     * @property date the day being rated: fixed when the flow opens (editable until midnight, then the next flow
     *   rates the next day).
     * @property feelingRows feeling keys in display order (SPEC §9.3).
     * @property selectedFeelings selected keys, including keys no longer in [feelingRows] (kept on save, D-015).
     * @property face 1–5 or `null` while not chosen.
     * @property week the last 7 days ending on [date], oldest first.
     */
    data class Content(
        val date: LocalDate,
        val feelingRows: List<List<String>>,
        val selectedFeelings: Set<String>,
        val face: Int?,
        val week: List<RatingDay>,
        val saving: Boolean = false,
        /** The NOTES widget is enabled: P13 offers "Weź na sesję" for the day's feelings (T-051). */
        val notesEnabled: Boolean = false,
        /** Feeling keys that are already items of the active note. */
        val feelingsInNote: Set<String> = emptySet(),
        /** P32: the therapy ended, the day can no longer be rated (T-074). */
        val readOnly: Boolean = false,
    ) : RatingUiState {
        /** Selected feelings that are shown as chips (in display order). */
        val visibleSelection: List<String> get() = feelingRows.flatten().filter { it in selectedFeelings }

        /** "Dalej" on P11: at least one visible feeling. */
        val canContinue: Boolean get() = visibleSelection.isNotEmpty() && !readOnly

        /** "Zapisz" on P12. */
        val canSave: Boolean get() = canContinue && face != null && !saving

        /** P13 "Weź na sesję" is shown. */
        val canTakeFeelingsToSession: Boolean get() = notesEnabled && visibleSelection.isNotEmpty() && !readOnly

        /** All of the day's feelings are in the note ("Weź na sesję" is on). */
        val feelingsTakenToSession: Boolean
            get() = visibleSelection.isNotEmpty() && visibleSelection.all { it in feelingsInNote }
    }
}

/** One day of the week history on P13; [face] is `null` without a rating. */
internal data class RatingDay(
    val date: LocalDate,
    val face: Int?,
)

internal sealed interface RatingEvent {
    data class ToggleFeeling(
        val key: String,
    ) : RatingEvent

    data class SelectFace(
        val face: Int,
    ) : RatingEvent

    data object Save : RatingEvent

    /**
     * P13 "Weź na sesję" for the day's feelings: [labels] (key → shown label) become note items, or are removed when
     * [added] is `false`. Only the feeling names go into the note, never the face or the date.
     */
    data class TakeFeelingsToSession(
        val added: Boolean,
        val labels: Map<String, String>,
    ) : RatingEvent

    /** "Cofnij" in the snackbar: reverts the last [TakeFeelingsToSession]. */
    data object UndoTakeFeelingsToSession : RatingEvent
}

internal sealed interface RatingEffect {
    /** The rating is stored; show P13. */
    data object Saved : RatingEffect

    /** Storing failed; the draft is kept so the patient can try again. */
    data object SaveFailed : RatingEffect

    /** The note changed after "Weź na sesję": snackbar with "Cofnij". */
    data class FeelingsTakenToSession(
        val added: Boolean,
    ) : RatingEffect
}

/** Feeling rows of the flow; the list itself lives in `:core:model` (SPEC §9.3). */
internal val RatingFeelingRows: List<List<String>> get() = Feelings.rows
