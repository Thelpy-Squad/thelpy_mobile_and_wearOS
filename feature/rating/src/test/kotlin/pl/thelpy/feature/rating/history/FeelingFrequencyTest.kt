package pl.thelpy.feature.rating.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import java.time.LocalDate

/** T-044 acceptance: frequency calculation of "Najczęstsze uczucia". */
class FeelingFrequencyTest {
    private val start = LocalDate.of(2026, 3, 2)

    private fun ratings(vararg feelings: Set<String>): List<Rating> =
        feelings.mapIndexed { index, set -> Rating(start.plusDays(index.toLong()), face = 3, feelings = set) }

    @Test
    fun countsDaysPerFeelingMostFrequentFirst() {
        val result =
            mostFrequentFeelings(
                ratings(
                    setOf(Feelings.UNEASE, Feelings.TIREDNESS),
                    setOf(Feelings.TIREDNESS),
                    setOf(Feelings.TIREDNESS, Feelings.UNEASE, Feelings.CALM),
                ),
            )
        assertEquals(
            listOf(
                FeelingCount(Feelings.TIREDNESS, 3),
                FeelingCount(Feelings.UNEASE, 2),
                FeelingCount(Feelings.CALM, 1),
            ),
            result,
        )
    }

    @Test
    fun tiesKeepTheDisplayOrderOfTheFeelingList() {
        val result = mostFrequentFeelings(ratings(setOf(Feelings.OVERWHELM, Feelings.JOY, Feelings.SADNESS)))
        assertEquals(listOf(Feelings.JOY, Feelings.SADNESS, Feelings.OVERWHELM), result.map { it.key })
    }

    @Test
    fun keepsAtMostTheLimit() {
        val result = mostFrequentFeelings(ratings(Feelings.all.toSet(), setOf(Feelings.SHAME)), limit = 5)
        assertEquals(5, result.size)
        assertEquals(FeelingCount(Feelings.SHAME, 2), result.first())
        assertEquals(
            listOf(Feelings.CALM, Feelings.JOY, Feelings.RELIEF, Feelings.GRATITUDE),
            result.drop(1).map { it.key },
        )
        assertEquals(MAX_FREQUENT_FEELINGS, mostFrequentFeelings(ratings(Feelings.all.toSet())).size)
    }

    @Test
    fun ignoresUnknownKeysAndEmptyInput() {
        val result = mostFrequentFeelings(ratings(setOf("nostalgia_v2", Feelings.FEAR), setOf("nostalgia_v2")))
        assertEquals(listOf(FeelingCount(Feelings.FEAR, 1)), result)
        assertTrue(mostFrequentFeelings(emptyList()).isEmpty())
        assertTrue(mostFrequentFeelings(ratings(emptySet(), emptySet())).isEmpty())
    }
}
