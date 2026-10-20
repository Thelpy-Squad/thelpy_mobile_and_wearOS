package pl.thelpy.feature.moments.describe

import pl.thelpy.core.model.MomentSource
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
     */
    data class Content(
        val date: LocalDate,
        val time: LocalTime,
        val today: LocalDate,
        val source: MomentSource,
        val tension: List<Float>?,
        val description: String,
        val feelings: Set<String>,
        val takeToSession: Boolean,
        val saving: Boolean = false,
    ) : DescribeMomentUiState {
        /** Something to save: a description, a feeling or "Weź na sesję". */
        val canSave: Boolean get() = description.isNotBlank() || feelings.isNotEmpty() || takeToSession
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

    data object Save : DescribeMomentEvent

    /** "Opiszę później": leave without changes; the moment stays "Do opisu". */
    data object Later : DescribeMomentEvent
}

internal sealed interface DescribeMomentEffect {
    /** Saved or postponed: close the screen. */
    data object Close : DescribeMomentEffect

    data object SaveFailed : DescribeMomentEffect
}
