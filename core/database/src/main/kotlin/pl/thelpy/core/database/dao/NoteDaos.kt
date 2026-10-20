package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.NoteItemEntity
import pl.thelpy.core.database.model.NoteSectionEntity
import pl.thelpy.core.database.model.ShareMode
import java.time.Instant

@Dao
public abstract class NoteCycleDao {
    @Query("SELECT * FROM note_cycle WHERE archived_at IS NULL ORDER BY started_at DESC LIMIT 1")
    public abstract fun observeActive(): Flow<NoteCycleEntity?>

    @Query("SELECT * FROM note_cycle WHERE archived_at IS NULL ORDER BY started_at DESC LIMIT 1")
    public abstract suspend fun getActive(): NoteCycleEntity?

    @Query("SELECT * FROM note_cycle WHERE id = :id")
    public abstract fun observe(id: String): Flow<NoteCycleEntity?>

    @Query("SELECT * FROM note_cycle WHERE id = :id")
    public abstract suspend fun get(id: String): NoteCycleEntity?

    /** Archive (P26), most recently archived first. */
    @Query("SELECT * FROM note_cycle WHERE archived_at IS NOT NULL ORDER BY archived_at DESC")
    public abstract fun observeArchived(): Flow<List<NoteCycleEntity>>

    /** Archives the active cycle (if any) at [archivedAt] and starts [newCycle]: there is always one active cycle. */
    @Transaction
    public open suspend fun startNewCycle(
        newCycle: NoteCycleEntity,
        archivedAt: Instant,
    ) {
        archiveActive(archivedAt)
        insert(newCycle.copy(archivedAt = null))
    }

    @Query("UPDATE note_cycle SET share_mode = :shareMode, shared_at = :sharedAt WHERE id = :id")
    public abstract suspend fun updateShareMode(
        id: String,
        shareMode: ShareMode,
        sharedAt: Instant?,
    ): Int

    /**
     * Points the active cycle [id] at another session (the next one was cancelled, moved or added, T-054) and clears
     * the session-day choice, which belonged to the previous session.
     */
    @Query(
        "UPDATE note_cycle SET session_id = :sessionId, share_mode = 'NONE', shared_at = NULL " +
            "WHERE id = :id AND archived_at IS NULL",
    )
    public abstract suspend fun retarget(
        id: String,
        sessionId: String?,
    ): Int

    @Insert
    public abstract suspend fun insert(cycle: NoteCycleEntity)

    @Query("UPDATE note_cycle SET archived_at = :archivedAt WHERE archived_at IS NULL")
    public abstract suspend fun archiveActive(archivedAt: Instant): Int
}

@Dao
public interface NoteContentDao {
    @Upsert
    public suspend fun upsertSection(section: NoteSectionEntity)

    @Query("SELECT * FROM note_section WHERE cycle_id = :cycleId ORDER BY section_key")
    public fun observeSections(cycleId: String): Flow<List<NoteSectionEntity>>

    @Query("SELECT * FROM note_section WHERE cycle_id = :cycleId ORDER BY section_key")
    public suspend fun sections(cycleId: String): List<NoteSectionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertItem(item: NoteItemEntity): Long

    @Query("SELECT * FROM note_item WHERE cycle_id = :cycleId ORDER BY added_at, id")
    public suspend fun items(cycleId: String): List<NoteItemEntity>

    @Query("SELECT * FROM note_item WHERE cycle_id = :cycleId ORDER BY added_at, id")
    public fun observeItems(cycleId: String): Flow<List<NoteItemEntity>>

    @Query("DELETE FROM note_item WHERE id = :id")
    public suspend fun deleteItem(id: String): Int

    /** Removes the "Weź na sesję" items of a moment (moment deleted or toggle turned off). */
    @Query("DELETE FROM note_item WHERE moment_id = :momentId")
    public suspend fun deleteItemsForMoment(momentId: String): Int
}
