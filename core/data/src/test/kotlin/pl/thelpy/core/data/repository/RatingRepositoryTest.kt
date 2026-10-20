package pl.thelpy.core.data.repository

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import java.time.Duration
import java.time.LocalDate

class RatingRepositoryTest : DataTest() {
    private val repository by lazy { LocalRatingRepository(db.ratingDao(), clock) }
    private val monday = LocalDate.of(2026, 3, 2)

    @Test
    fun savedRatingIsObservedAndReplacedKeepingCreatedAt() =
        runTest {
            repository.observeRating(monday).test {
                assertNull(awaitItem())

                repository.save(Rating(monday, face = 3, feelings = setOf(Feelings.CALM, Feelings.TIREDNESS)))
                assertEquals(Rating(monday, 3, setOf(Feelings.CALM, Feelings.TIREDNESS)), awaitItem())

                val createdAt = clock.instant()
                clock.advanceBy(Duration.ofHours(2))
                repository.save(Rating(monday, face = 4, feelings = setOf(Feelings.JOY)))
                assertEquals(Rating(monday, 4, setOf(Feelings.JOY)), awaitItem())

                val stored = checkNotNull(db.ratingDao().get(monday))
                assertEquals(createdAt, stored.createdAt)
                assertEquals(clock.instant(), stored.updatedAt)
            }
        }

    @Test
    fun rangeAndDelete() =
        runTest {
            (1..9).forEach { day ->
                repository.save(Rating(LocalDate.of(2026, 3, day), face = 1 + day % 5, emptySet()))
            }

            val week = repository.observeRatings(monday, monday.plusDays(6)).first()
            assertEquals((2..8).map { LocalDate.of(2026, 3, it) }, week.map { it.date })

            repository.delete(monday)
            assertNull(repository.observeRating(monday).first())
            assertEquals(6, repository.observeRatings(monday, monday.plusDays(6)).first().size)
        }

    @Test
    fun unknownFeelingKeysAreKept() =
        runTest {
            repository.save(Rating(monday, face = 2, feelings = setOf("nostalgia_v2")))

            assertEquals(setOf("nostalgia_v2"), repository.observeRating(monday).first()?.feelings)
        }
}
