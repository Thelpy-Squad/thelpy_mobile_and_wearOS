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
    ) : RatingUiState {
        /** Selected feelings that are shown as chips (in display order). */
        val visibleSelection: List<String> get() = feelingRows.flatten().filter { it in selectedFeelings }

        /** "Dalej" on P11: at least one visible feeling. */
        val canContinue: Boolean get() = visibleSelection.isNotEmpty()

        /** "Zapisz" on P12. */
        val canSave: Boolean get() = canContinue && face != null && !saving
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
}

internal sealed interface RatingEffect {
    /** The rating is stored; show P13. */
    data object Saved : RatingEffect

    /** Storing failed; the draft is kept so the patient can try again. */
    data object SaveFailed : RatingEffect
}

/** Feeling rows of the flow; the list itself lives in `:core:model` (SPEC §9.3). */
internal val RatingFeelingRows: List<List<String>> get() = Feelings.rows
