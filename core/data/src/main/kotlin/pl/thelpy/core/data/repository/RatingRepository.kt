package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.database.dao.RatingDao
import pl.thelpy.core.database.model.RatingEntity
import pl.thelpy.core.model.Rating
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** Daily wellbeing ratings. Local only: this repository has no network path (SPEC §7.1, tested). */
public interface RatingRepository {
    public fun observeRating(date: LocalDate): Flow<Rating?>

    /** Ratings with `from <= date <= to`, oldest first; days without a rating are absent. */
    public fun observeRatings(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Rating>>

    /** Creates or replaces the rating of `rating.date` (one rating per day). */
    public suspend fun save(rating: Rating)

    public suspend fun delete(date: LocalDate)
}

internal class LocalRatingRepository
    @Inject
    constructor(
        private val ratingDao: RatingDao,
        private val clock: Clock,
    ) : RatingRepository {
        override fun observeRating(date: LocalDate): Flow<Rating?> =
            ratingDao.observe(date).map { it?.toModel() }.distinctUntilChanged()

        override fun observeRatings(
            from: LocalDate,
            to: LocalDate,
        ): Flow<List<Rating>> =
            ratingDao
                .observeBetween(from, to)
                .map { list -> list.map { it.toModel() } }
                .distinctUntilChanged()

        override suspend fun save(rating: Rating) {
            val now = clock.instant()
            val createdAt = ratingDao.get(rating.date)?.createdAt ?: now
            ratingDao.save(
                RatingEntity(date = rating.date, face = rating.face, createdAt = createdAt, updatedAt = now),
                rating.feelings,
            )
        }

        override suspend fun delete(date: LocalDate) {
            ratingDao.delete(date)
        }
    }
