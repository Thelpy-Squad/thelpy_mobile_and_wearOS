package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.database.model.BaselineEntity
import pl.thelpy.core.database.model.EdaSampleEntity
import pl.thelpy.core.database.model.IbiSampleEntity
import pl.thelpy.core.database.model.MotionSampleEntity
import pl.thelpy.core.database.model.SensorBatchReceiptEntity
import pl.thelpy.core.database.model.SensorWindowEntity
import java.time.Instant

/** Idempotent ingestion of watch batches (SPEC §10.1). */
@Dao
public abstract class SensorBatchDao {
    /**
     * Stores the receipt and the samples in one transaction. Returns false (and stores nothing) when the batch id was
     * already stored. Samples with an already stored key (timestamp; for IBIs timestamp and position) are ignored.
     */
    @Transaction
    public open suspend fun ingest(
        receipt: SensorBatchReceiptEntity,
        ibi: List<IbiSampleEntity>,
        eda: List<EdaSampleEntity>,
        motion: List<MotionSampleEntity>,
    ): Boolean {
        if (insertReceipt(receipt) == NOT_INSERTED) return false
        insertIbi(ibi)
        insertEda(eda)
        insertMotion(motion)
        return true
    }

    @Query("SELECT EXISTS(SELECT 1 FROM sensor_batch_receipt WHERE batch_id = :batchId)")
    public abstract suspend fun isStored(batchId: String): Boolean

    /** Receipt time of the newest stored batch (W-004 "last data from the watch"); `null` without receipts. */
    @Query("SELECT MAX(received_at) FROM sensor_batch_receipt")
    public abstract fun observeLastReceivedAt(): Flow<Instant?>

    /** Retention of receipts (same 7 days as raw samples). */
    @Query("DELETE FROM sensor_batch_receipt WHERE received_at < :cutoff")
    public abstract suspend fun deleteReceiptsBefore(cutoff: Instant): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertReceipt(receipt: SensorBatchReceiptEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertIbi(samples: List<IbiSampleEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertEda(samples: List<EdaSampleEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertMotion(samples: List<MotionSampleEntity>)

    private companion object {
        const val NOT_INSERTED = -1L
    }
}

/** Raw samples for the pipeline (`from <= ts < to`) and their retention. */
@Dao
public abstract class SensorSampleDao {
    /** In the watch's order: equal timestamps (IBIs of one data point) by their position [IbiSampleEntity.seq]. */
    @Query("SELECT * FROM ibi_sample WHERE ts >= :from AND ts < :to ORDER BY ts, seq")
    public abstract suspend fun ibiBetween(
        from: Instant,
        to: Instant,
    ): List<IbiSampleEntity>

    @Query("SELECT * FROM eda_sample WHERE ts >= :from AND ts < :to ORDER BY ts")
    public abstract suspend fun edaBetween(
        from: Instant,
        to: Instant,
    ): List<EdaSampleEntity>

    @Query("SELECT * FROM motion_sample WHERE ts >= :from AND ts < :to ORDER BY ts")
    public abstract suspend fun motionBetween(
        from: Instant,
        to: Instant,
    ): List<MotionSampleEntity>

    /** Deletes every raw sample with `ts < cutoff` (RetentionWorker, 7 days). Returns the number of rows deleted. */
    @Transaction
    public open suspend fun deleteRawSamplesBefore(cutoff: Instant): Int =
        deleteIbiBefore(cutoff) + deleteEdaBefore(cutoff) + deleteMotionBefore(cutoff)

    @Query("DELETE FROM ibi_sample WHERE ts < :cutoff")
    public abstract suspend fun deleteIbiBefore(cutoff: Instant): Int

    @Query("DELETE FROM eda_sample WHERE ts < :cutoff")
    public abstract suspend fun deleteEdaBefore(cutoff: Instant): Int

    @Query("DELETE FROM motion_sample WHERE ts < :cutoff")
    public abstract suspend fun deleteMotionBefore(cutoff: Instant): Int
}

/** Analysis windows and baselines (kept for the therapy duration). */
@Dao
public interface SensorWindowDao {
    @Upsert
    public suspend fun upsertWindows(windows: List<SensorWindowEntity>)

    /** Windows with `from <= window_start < to`, oldest first. */
    @Query("SELECT * FROM sensor_window WHERE window_start >= :from AND window_start < :to ORDER BY window_start")
    public suspend fun windowsBetween(
        from: Instant,
        to: Instant,
    ): List<SensorWindowEntity>

    @Query("SELECT * FROM sensor_window WHERE window_start >= :from AND window_start < :to ORDER BY window_start")
    public fun observeWindowsBetween(
        from: Instant,
        to: Instant,
    ): Flow<List<SensorWindowEntity>>

    @Query("SELECT * FROM sensor_window ORDER BY window_start DESC LIMIT 1")
    public suspend fun latestWindow(): SensorWindowEntity?

    /** Start of the oldest stored window (learning period start, T-066); `null` without windows. */
    @Query("SELECT MIN(window_start) FROM sensor_window")
    public suspend fun earliestWindowStart(): Instant?

    @Query("SELECT MIN(window_start) FROM sensor_window")
    public fun observeEarliestWindowStart(): Flow<Instant?>

    @Upsert
    public suspend fun upsertBaseline(baseline: BaselineEntity)

    @Query("SELECT * FROM baseline ORDER BY computed_at DESC LIMIT 1")
    public fun observeLatestBaseline(): Flow<BaselineEntity?>

    @Query("SELECT * FROM baseline ORDER BY computed_at DESC LIMIT 1")
    public suspend fun latestBaseline(): BaselineEntity?
}
