package pl.thelpy.feature.moments.list

import pl.thelpy.core.model.MomentSource
import java.time.LocalDate
import java.time.LocalTime

/** P17 Momenty. */
internal sealed interface MomentListUiState {
    data object Loading : MomentListUiState

    /** No moments at all. */
    data class Empty(
        val learning: LearningPeriod?,
    ) : MomentListUiState

    /**
     * @param days moments matching [filter], grouped by day (Europe/Warsaw), newest first; may be empty when every
     *   moment is described and [filter] is [MomentFilter.TO_DESCRIBE].
     */
    data class Content(
        val filter: MomentFilter,
        val days: List<MomentDay>,
        val toDescribeCount: Int,
        val learning: LearningPeriod?,
        val today: LocalDate,
    ) : MomentListUiState
}

/** "Do opisu / Wszystkie". */
internal enum class MomentFilter { TO_DESCRIBE, ALL }

/** The watch is still learning the patient's calm (no baseline yet, SPEC §10.3): moments are manual meanwhile. */
internal data class LearningPeriod(
    val days: Int,
)

internal data class MomentDay(
    val date: LocalDate,
    val moments: List<MomentListItem>,
)

/** One card; no HR/HRV values, only what the patient wrote. */
internal data class MomentListItem(
    val id: String,
    val time: LocalTime,
    val source: MomentSource,
    val toDescribe: Boolean,
    val takeToSession: Boolean,
    val description: String?,
    val feelings: Set<String>,
)

internal sealed interface MomentListEvent {
    data class FilterSelected(
        val filter: MomentFilter,
    ) : MomentListEvent

    data class MomentClicked(
        val id: String,
    ) : MomentListEvent
}

internal sealed interface MomentListEffect {
    /** A moment to describe opens P16. */
    data class OpenDescribe(
        val id: String,
    ) : MomentListEffect

    /** A described moment opens P18. */
    data class OpenDetail(
        val id: String,
    ) : MomentListEffect
}
