package pl.thelpy.feature.rating.history

import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.feature.rating.RatingDay
import java.time.LocalDate

/** Sample P14 states for previews and screenshot tests (fixture persona P-27, today Monday 2026-03-02). */
internal object RatingHistoryPreviewData {
    val today: LocalDate = LocalDate.of(2026, 3, 2)

    private val feelingSets: List<Set<String>> =
        listOf(
            setOf(Feelings.CALM, Feelings.TIREDNESS),
            setOf(Feelings.UNEASE, Feelings.TIREDNESS, Feelings.SADNESS),
            setOf(Feelings.CALM, Feelings.JOY),
            setOf(Feelings.TIREDNESS, Feelings.RELIEF),
            setOf(Feelings.CALM, Feelings.GRATITUDE, Feelings.CURIOSITY),
        )

    /** Faces of the last 7 days, oldest first (SPEC §9.2 seed 3, 2, none, 4, 4, 5, plus today 4). */
    private val weekFaces: List<Int?> = listOf(3, 2, null, 4, 4, 5, 4)

    /** Faces of the last 30 days, oldest first; `.` = no rating. */
    private val monthFaces: List<Int?> = faces("34.2345.332.443..23454.32.4454")

    fun week(): RatingHistoryUiState = state(HistoryPeriod.Week, weekFaces)

    fun month(): RatingHistoryUiState = state(HistoryPeriod.Month, monthFaces)

    /** Two ratings in the week: "little data". */
    fun littleData(): RatingHistoryUiState = state(HistoryPeriod.Week, faces("....3.4"))

    /** One character per day, oldest first: a digit is the face, `.` is a day without rating. */
    private fun faces(days: String): List<Int?> = days.map { it.digitToIntOrNull() }

    private fun state(
        period: HistoryPeriod,
        faces: List<Int?>,
    ): RatingHistoryUiState {
        val from = today.minusDays(period.days - 1L)
        val ratings =
            faces.mapIndexedNotNull { index, face ->
                face?.let { Rating(from.plusDays(index.toLong()), it, feelingSets[index % feelingSets.size]) }
            }
        val days = faces.mapIndexed { index, face -> RatingDay(from.plusDays(index.toLong()), face) }
        return if (ratings.size < MIN_RATED_DAYS) {
            RatingHistoryUiState.Empty(period, days)
        } else {
            RatingHistoryUiState.Content(period, days, mostFrequentFeelings(ratings))
        }
    }
}
