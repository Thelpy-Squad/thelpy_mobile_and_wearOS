package pl.thelpy.feature.rating.history

import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.feature.rating.RatingDay

/** P14 period switch ("7 dni" / "30 dni"). */
internal enum class HistoryPeriod(
    val days: Int,
) {
    Week(days = 7),
    Month(days = 30),
}

/** A feeling and the number of rated days it was chosen on. */
internal data class FeelingCount(
    val key: String,
    val days: Int,
)

/** P14 Historia samopoczucia: one face per day of the period, the most frequent feelings. No trends, no scores. */
internal sealed interface RatingHistoryUiState {
    data object Loading : RatingHistoryUiState

    /**
     * @property days every day of [period] ending today, oldest first ([RatingDay.face] `null` = no rating).
     * @property frequentFeelings at most [MAX_FREQUENT_FEELINGS], most frequent first.
     */
    data class Content(
        val period: HistoryPeriod,
        val days: List<RatingDay>,
        val frequentFeelings: List<FeelingCount>,
    ) : RatingHistoryUiState

    /** Fewer than [MIN_RATED_DAYS] rated days in [period]: the days are shown, the feelings are not (yet). */
    data class Empty(
        val period: HistoryPeriod,
        val days: List<RatingDay>,
    ) : RatingHistoryUiState
}

internal sealed interface RatingHistoryEvent {
    data class SelectPeriod(
        val period: HistoryPeriod,
    ) : RatingHistoryEvent
}

/** Below this many rated days a frequency says nothing, so P14 shows its empty state ("little data"). */
internal const val MIN_RATED_DAYS: Int = 3

internal const val MAX_FREQUENT_FEELINGS: Int = 5

/**
 * The [limit] feelings chosen on the most rated days, most frequent first; ties keep the display order of
 * [Feelings.known]. Retired keys (D-095) still count; unknown keys (D-015) are kept in storage but not shown.
 */
internal fun mostFrequentFeelings(
    ratings: List<Rating>,
    limit: Int = MAX_FREQUENT_FEELINGS,
): List<FeelingCount> {
    val counts =
        ratings
            .flatMap { it.feelings }
            .filter(Feelings::isKnown)
            .groupingBy { it }
            .eachCount()
    return Feelings.known
        .mapNotNull { key -> counts[key]?.let { FeelingCount(key, it) } }
        .sortedByDescending { it.days }
        .take(limit)
}
