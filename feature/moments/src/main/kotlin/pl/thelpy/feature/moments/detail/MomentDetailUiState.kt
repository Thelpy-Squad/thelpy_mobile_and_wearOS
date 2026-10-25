package pl.thelpy.feature.moments.detail

import pl.thelpy.core.model.MomentSource
import pl.thelpy.feature.moments.common.MomentTension
import java.time.LocalDate
import java.time.LocalTime

/** P18 Szczegóły momentu. */
internal sealed interface MomentDetailUiState {
    data object Loading : MomentDetailUiState

    /** The moment does not exist (deleted meanwhile, or a stale link). */
    data object NotFound : MomentDetailUiState

    /**
     * @param tension relative tension −15…+15 min, `null` without watch data for the moment.
     * @param description `null` when nothing was written.
     * @param feelings feeling keys (D-015); keys the app no longer knows are kept but not shown.
     * @param described the moment was described (P16 "Zapisz"); otherwise it is still "Do opisu".
     * @param confirmingDelete the "Usunąć ten moment?" dialog is open.
     * @param readOnly the therapy ended (P32, T-074): no "Weź na sesję", "Edytuj" or "Usuń", a neutral banner instead.
     */
    data class Content(
        val date: LocalDate,
        val time: LocalTime,
        val today: LocalDate,
        val source: MomentSource,
        val tension: MomentTension?,
        val description: String?,
        val feelings: Set<String>,
        val takeToSession: Boolean,
        val described: Boolean,
        val confirmingDelete: Boolean = false,
        val busy: Boolean = false,
        val readOnly: Boolean = false,
    ) : MomentDetailUiState
}

internal sealed interface MomentDetailEvent {
    /** "Edytuj" / "Opisz": P16 with this moment. */
    data object Edit : MomentDetailEvent

    /**
     * "Weź na sesję" toggled. [sessionItemLabel] is the note item label (`moments_session_item_*` by source): no time
     * and no description, because a shared note carries it to the therapist (D-039).
     */
    data class TakeToSessionChanged(
        val added: Boolean,
        val sessionItemLabel: String,
    ) : MomentDetailEvent

    /** "Usuń": opens the confirmation. */
    data object DeleteRequested : MomentDetailEvent

    data object DeleteConfirmed : MomentDetailEvent

    data object DeleteDismissed : MomentDetailEvent
}

internal sealed interface MomentDetailEffect {
    data class OpenEdit(
        val momentId: String,
    ) : MomentDetailEffect

    /** The moment was deleted: leave the screen. */
    data object Deleted : MomentDetailEffect

    data object ActionFailed : MomentDetailEffect
}
