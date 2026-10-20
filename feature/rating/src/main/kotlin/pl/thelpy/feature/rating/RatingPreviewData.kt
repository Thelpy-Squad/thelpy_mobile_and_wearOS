package pl.thelpy.feature.rating

import pl.thelpy.core.model.Feelings
import java.time.LocalDate

/** Sample states for previews and screenshot tests (fixture persona P-27, Monday 2026-03-02). */
internal object RatingPreviewData {
    val date: LocalDate = LocalDate.of(2026, 3, 2)

    val threeFeelings: Set<String> = setOf(Feelings.CALM, Feelings.TIREDNESS, Feelings.UNEASE)

    /** Faces of the six days before [date] (SPEC §9.2 seed: 3, 2, none, 4, 4, 5). */
    private val previousFaces: List<Int?> = listOf(3, 2, null, 4, 4, 5)

    fun content(
        feelings: Set<String> = emptySet(),
        face: Int? = null,
        todayFace: Int? = null,
        saving: Boolean = false,
    ): RatingUiState.Content =
        RatingUiState.Content(
            date = date,
            feelingRows = RatingFeelingRows,
            selectedFeelings = feelings,
            face = face,
            week =
                (previousFaces + todayFace).mapIndexed { index, dayFace ->
                    RatingDay(date.minusDays((previousFaces.size - index).toLong()), dayFace)
                },
            saving = saving,
        )
}
