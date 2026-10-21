package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * What already left the phone, counted from the outbox state (P30, T-073): synced task completions, synced moment
 * counter days and shared notes. Counts only; no content is read.
 */
@Dao
public interface SentHistoryDao {
    @Query("SELECT COUNT(*) FROM task_completion WHERE sync_state = 'SYNCED'")
    public fun observeSentTaskCompletions(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT date) FROM moment_bucket WHERE sync_state = 'SYNCED'")
    public fun observeSentMomentCounterDays(): Flow<Int>

    @Query("SELECT COUNT(*) FROM note_cycle WHERE share_mode = 'SHARED' AND shared_at IS NOT NULL")
    public fun observeSharedNotes(): Flow<Int>
}
