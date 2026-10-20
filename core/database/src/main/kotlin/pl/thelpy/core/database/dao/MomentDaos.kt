package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.database.model.MomentBucketEntity
import pl.thelpy.core.database.model.MomentEntity
import pl.thelpy.core.database.model.MomentFeelingEntity
import pl.thelpy.core.database.model.MomentWithFeelings
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import java.time.Instant
import java.time.LocalDate

@Dao
@Suppress("TooManyFunctions") // One query per screen need (P15–P19, detection).
public abstract class MomentDao {
    /** Creates or updates [moment] and replaces its feelings. */
    @Transaction
    public open suspend fun save(
        moment: MomentEntity,
        feelings: Set<String>,
    ) {
        upsertMoment(moment)
        deleteFeelings(moment.id)
        insertFeelings(feelings.map { MomentFeelingEntity(moment.id, it) })
    }

    /** All moments, newest first (P17 "Wszystkie"). */
    @Transaction
    @Query("SELECT * FROM moment ORDER BY started_at DESC, id")
    public abstract fun observeAll(): Flow<List<MomentWithFeelings>>

    /** Moments with [status], newest first (P17 "Do opisu"). */
    @Transaction
    @Query("SELECT * FROM moment WHERE status = :status ORDER BY started_at DESC, id")
    public abstract fun observeByStatus(status: MomentStatus): Flow<List<MomentWithFeelings>>

    @Transaction
    @Query("SELECT * FROM moment WHERE id = :id")
    public abstract fun observe(id: String): Flow<MomentWithFeelings?>

    @Query("SELECT * FROM moment WHERE id = :id")
    public abstract suspend fun get(id: String): MomentEntity?

    /** Start of the latest moment (cooldown after a moment, SPEC §10.3). */
    @Query("SELECT MAX(started_at) FROM moment")
    public abstract suspend fun latestStartedAt(): Instant?

    /** Moments of [source] with `from <= started_at < to` (daily prompt limit). */
    @Query("SELECT COUNT(*) FROM moment WHERE source = :source AND started_at >= :from AND started_at < :to")
    public abstract suspend fun countBetween(
        source: MomentSource,
        from: Instant,
        to: Instant,
    ): Int

    /** Deletes the moment and (cascade) its feelings. */
    @Query("DELETE FROM moment WHERE id = :id")
    public abstract suspend fun delete(id: String): Int

    @Upsert
    public abstract suspend fun upsertMoment(moment: MomentEntity)

    @Query("DELETE FROM moment_feeling WHERE moment_id = :momentId")
    public abstract suspend fun deleteFeelings(momentId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertFeelings(feelings: List<MomentFeelingEntity>)
}

@Dao
public abstract class MomentBucketDao {
    /** Adds one moment to its bucket and marks the bucket for upload. */
    @Transaction
    public open suspend fun increment(
        date: LocalDate,
        partOfDay: PartOfDay,
        source: MomentSource,
    ) {
        val count = get(date, partOfDay, source)?.count ?: 0
        upsert(MomentBucketEntity(date, partOfDay, source, count + 1, SyncState.PENDING))
    }

    /** Buckets with `from <= date <= to` (P27 preview, weekly upload). */
    @Query("SELECT * FROM moment_bucket WHERE date BETWEEN :from AND :to ORDER BY date, part_of_day, source")
    public abstract fun observeBetween(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<MomentBucketEntity>>

    /** Outbox: buckets changed since the last upload. */
    @Query("SELECT * FROM moment_bucket WHERE sync_state = 'PENDING' ORDER BY date, part_of_day, source")
    public abstract suspend fun pending(): List<MomentBucketEntity>

    /**
     * Marks a bucket as uploaded only if its count is still [uploadedCount]; an increment that raced with the upload
     * keeps it PENDING. Returns the number of rows updated (0 or 1).
     */
    @Query(
        "UPDATE moment_bucket SET sync_state = 'SYNCED' " +
            "WHERE date = :date AND part_of_day = :partOfDay AND source = :source AND count = :uploadedCount",
    )
    public abstract suspend fun markSynced(
        date: LocalDate,
        partOfDay: PartOfDay,
        source: MomentSource,
        uploadedCount: Int,
    ): Int

    /**
     * Removes one moment from its bucket (moment deleted) and marks the bucket for upload; never below zero. A bucket
     * that reaches zero stays (count 0) so the server learns about the change.
     */
    @Transaction
    public open suspend fun decrement(
        date: LocalDate,
        partOfDay: PartOfDay,
        source: MomentSource,
    ) {
        val current = get(date, partOfDay, source) ?: return
        upsert(current.copy(count = (current.count - 1).coerceAtLeast(0), syncState = SyncState.PENDING))
    }

    /** Buckets with `from <= date <= to` (weekly upload). */
    @Query("SELECT * FROM moment_bucket WHERE date BETWEEN :from AND :to ORDER BY date, part_of_day, source")
    public abstract suspend fun between(
        from: LocalDate,
        to: LocalDate,
    ): List<MomentBucketEntity>

    @Query("SELECT * FROM moment_bucket WHERE date = :date AND part_of_day = :partOfDay AND source = :source")
    public abstract suspend fun get(
        date: LocalDate,
        partOfDay: PartOfDay,
        source: MomentSource,
    ): MomentBucketEntity?

    @Upsert
    public abstract suspend fun upsert(bucket: MomentBucketEntity)
}
