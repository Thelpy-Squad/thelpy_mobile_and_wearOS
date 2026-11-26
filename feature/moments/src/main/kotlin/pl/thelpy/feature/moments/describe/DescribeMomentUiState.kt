package pl.thelpy.feature.moments.describe

import pl.thelpy.core.model.MomentSource
import pl.thelpy.feature.moments.common.MomentTension
import java.time.LocalDate
import java.time.LocalTime

/** P16 Opis momentu. */
internal sealed interface DescribeMomentUiState {
    data object Loading : DescribeMomentUiState

    /** The moment does not exist (deleted, or a stale notification / deep link). */
    data object NotFound : DescribeMomentUiState

    /**
     * @param tension relative tension −15…+15 min for the `TensionChart`, `null` without watch data for the moment.
     * @param feelings selected feeling keys (D-015), including keys the app no longer shows.
     * @param readOnly the therapy ended (P32, T-074): the moment is shown without editing, with a neutral banner.
     * @param showSliders the arousal field test is on: the two sliders are shown and required to save.
     * @param arousal "Pobudzenie" 0–100, `null` until the patient chooses a position.
     * @param valence "Nastrój" 0–100, `null` until the patient chooses a position.
     */
    data class Content(
        val date: LocalDate,
        val time: LocalTime,
        val today: LocalDate,
        val source: MomentSource,
        val tension: MomentTension?,
        val description: String,
        val feelings: Set<String>,
        val takeToSession: Boolean,
        val saving: Boolean = false,
        val readOnly: Boolean = false,
        val showSliders: Boolean = false,
        val arousal: Int? = null,
        val valence: Int? = null,
    ) : DescribeMomentUiState {
        /**
         * Something to save: with the sliders, both of them (the description and feelings stay optional); otherwise a
         * description, a feeling or "Weź na sesję".
         */
        val canSave: Boolean
            get() =
                if (showSliders) {
                    arousal != null && valence != null
                } else {
                    description.isNotBlank() || feelings.isNotEmpty() || takeToSession
                }
    }
}

internal sealed interface DescribeMomentEvent {
    data class DescriptionChanged(
        val text: String,
    ) : DescribeMomentEvent

    data class FeelingToggled(
        val key: String,
    ) : DescribeMomentEvent

    data class TakeToSessionChanged(
        val added: Boolean,
    ) : DescribeMomentEvent

    /** "Pobudzenie" slider (arousal field test). */
    data class ArousalChanged(
        val value: Int,
    ) : DescribeMomentEvent

    /** "Nastrój" slider (arousal field test). */
    data class ValenceChanged(
        val value: Int,
    ) : DescribeMomentEvent

    /** "Cofnij" in the snackbar after [TakeToSessionChanged]: the toggle goes back. */
    data object UndoTakeToSession : DescribeMomentEvent

    /**
     * "Zapisz". [sessionItemLabel] is the text of the note item if the moment is taken to the session (T-051): the
     * source only ("Moment z zegarka"), never the time or the description.
     */
    data class Save(
        val sessionItemLabel: String,
    ) : DescribeMomentEvent

    /** "Opiszę później": leave without changes; the moment stays "Do opisu". */
    data object Later : DescribeMomentEvent
}

internal sealed interface DescribeMomentEffect {
    /** Saved or postponed: close the screen. */
    data object Close : DescribeMomentEffect

    data object SaveFailed : DescribeMomentEffect

    /** "Weź na sesję" changed: snackbar with "Cofnij". */
    data class TakeToSessionToggled(
        val added: Boolean,
    ) : DescribeMomentEffect
}
