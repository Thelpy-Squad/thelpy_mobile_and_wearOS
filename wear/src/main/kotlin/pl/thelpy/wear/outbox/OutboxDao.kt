package pl.thelpy.wear.outbox

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Suppress("TooManyFunctions") // One query per outbox need (two queues, counters, retention).
@Dao
internal abstract class OutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertBatch(batch: PendingBatch): Long

    /** Oldest data first (ties by storage time, then id). */
    @Query("SELECT * FROM pending_batch ORDER BY window_start, created_at, batch_id")
    abstract suspend fun batches(): List<PendingBatch>

    @Query("SELECT MIN(window_start) FROM pending_batch")
    abstract suspend fun oldestWindowStart(): Instant?

    @Query("SELECT COUNT(*) FROM pending_batch")
    abstract fun observeBatchCount(): Flow<Int>

    @Query("UPDATE pending_batch SET attempts = attempts + 1, last_attempt_at = :at WHERE batch_id = :batchId")
    abstract suspend fun recordAttempt(
        batchId: String,
        at: Instant,
    ): Int

    @Query("DELETE FROM pending_batch WHERE batch_id = :batchId")
    abstract suspend fun deleteBatch(batchId: String): Int

    @Query("DELETE FROM pending_batch WHERE created_at < :cutoff")
    abstract suspend fun deleteBatchesCreatedBefore(cutoff: Instant): Int

    @Query("DELETE FROM pending_batch")
    abstract suspend fun deleteAllBatches()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertMark(mark: PendingMark): Long

    @Query("SELECT * FROM pending_mark ORDER BY created_at, id")
    abstract suspend fun marks(): List<PendingMark>

    @Query("SELECT COUNT(*) FROM pending_mark")
    abstract fun observeMarkCount(): Flow<Int>

    @Query("DELETE FROM pending_mark WHERE id = :id")
    abstract suspend fun deleteMark(id: String): Int

    @Query("DELETE FROM pending_mark WHERE created_at < :cutoff")
    abstract suspend fun deleteMarksCreatedBefore(cutoff: Instant): Int

    @Query("DELETE FROM pending_mark")
    abstract suspend fun deleteAllMarks()

    @Query("SELECT value FROM outbox_counter WHERE name = :name")
    abstract suspend fun counter(name: String): Long?

    @Query("SELECT value FROM outbox_counter WHERE name = :name")
    abstract fun observeCounter(name: String): Flow<Long?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putCounter(counter: OutboxCounter)

    @Query("DELETE FROM outbox_counter")
    abstract suspend fun deleteAllCounters()

    /** Deletes batches and marks stored before [cutoff] and adds them to the dropped counters, in one transaction. */
    @Transaction
    open suspend fun prune(cutoff: Instant): Pruned {
        val batches = deleteBatchesCreatedBefore(cutoff)
        val marks = deleteMarksCreatedBefore(cutoff)
        addToCounter(DROPPED_BATCHES, batches)
        addToCounter(DROPPED_MARKS, marks)
        return Pruned(batches = batches, marks = marks)
    }

    /** Empties the outbox, counters included ("Usuń dane z zegarka"). */
    @Transaction
    open suspend fun deleteAll() {
        deleteAllBatches()
        deleteAllMarks()
        deleteAllCounters()
    }

    private suspend fun addToCounter(
        name: String,
        delta: Int,
    ) {
        if (delta > 0) putCounter(OutboxCounter(name, (counter(name) ?: 0) + delta))
    }

    companion object {
        const val DROPPED_BATCHES: String = "dropped_batches"
        const val DROPPED_MARKS: String = "dropped_marks"
    }
}

/** What one retention pass deleted. */
internal data class Pruned(
    val batches: Int,
    val marks: Int,
)
