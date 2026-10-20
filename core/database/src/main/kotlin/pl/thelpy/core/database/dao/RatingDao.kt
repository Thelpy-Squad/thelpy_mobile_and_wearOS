package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.database.model.RatingEntity
import pl.thelpy.core.database.model.RatingFeelingEntity
import pl.thelpy.core.database.model.RatingWithFeelings
import java.time.LocalDate

@Dao
public abstract class RatingDao {
    /** Creates or replaces the rating of [rating]'s date together with its feelings. */
    @Transaction
    public open suspend fun save(
        rating: RatingEntity,
        feelings: Set<String>,
    ) {
        upsertRating(rating)
        deleteFeelings(rating.date)
        insertFeelings(feelings.map { RatingFeelingEntity(rating.date, it) })
    }

    @Transaction
    @Query("SELECT * FROM rating WHERE date = :date")
    public abstract fun observe(date: LocalDate): Flow<RatingWithFeelings?>

    /** Ratings with `from <= date <= to`, oldest first. */
    @Transaction
    @Query("SELECT * FROM rating WHERE date BETWEEN :from AND :to ORDER BY date")
    public abstract fun observeBetween(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<RatingWithFeelings>>

    @Query("SELECT * FROM rating WHERE date = :date")
    public abstract suspend fun get(date: LocalDate): RatingEntity?

    /** Deletes the rating and (cascade) its feelings. */
    @Query("DELETE FROM rating WHERE date = :date")
    public abstract suspend fun delete(date: LocalDate): Int

    @Upsert
    public abstract suspend fun upsertRating(rating: RatingEntity)

    @Query("DELETE FROM rating_feeling WHERE date = :date")
    public abstract suspend fun deleteFeelings(date: LocalDate)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertFeelings(feelings: List<RatingFeelingEntity>)
}
