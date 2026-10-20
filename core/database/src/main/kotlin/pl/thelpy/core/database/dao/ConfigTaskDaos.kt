package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.database.model.TaskEntity
import java.time.LocalDate

@Dao
public interface ConfigCacheDao {
    @Query("SELECT * FROM config_cache WHERE id = 1")
    public fun observe(): Flow<ConfigCacheEntity?>

    @Query("SELECT * FROM config_cache WHERE id = 1")
    public suspend fun get(): ConfigCacheEntity?

    @Upsert
    public suspend fun upsert(entity: ConfigCacheEntity)

    @Query("DELETE FROM config_cache")
    public suspend fun clear()
}

@Dao
public abstract class TaskDao {
    @Query("SELECT * FROM task ORDER BY title, id")
    public abstract fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM task WHERE active = 1 ORDER BY title, id")
    public abstract fun observeActive(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM task WHERE id = :id")
    public abstract fun observe(id: String): Flow<TaskEntity?>

    @Query("SELECT * FROM task ORDER BY title, id")
    public abstract suspend fun getAll(): List<TaskEntity>

    /** Replaces every task with the server's list (completions are kept, they have no foreign key). */
    @Transaction
    public open suspend fun replaceAll(tasks: List<TaskEntity>) {
        deleteAll()
        insertAll(tasks)
    }

    @Insert
    public abstract suspend fun insertAll(tasks: List<TaskEntity>)

    @Query("DELETE FROM task")
    public abstract suspend fun deleteAll()
}

@Dao
public interface TaskCompletionDao {
    @Insert
    public suspend fun insert(completion: TaskCompletionEntity)

    @Query("SELECT * FROM task_completion WHERE task_id = :taskId ORDER BY date DESC, id")
    public fun observeForTask(taskId: String): Flow<List<TaskCompletionEntity>>

    /** Completions with `from <= date <= to`. */
    @Query("SELECT * FROM task_completion WHERE date BETWEEN :from AND :to ORDER BY date, id")
    public fun observeBetween(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<TaskCompletionEntity>>

    /** Outbox: completions not yet uploaded, oldest first. */
    @Query("SELECT * FROM task_completion WHERE sync_state = 'PENDING' ORDER BY date, id")
    public suspend fun pending(): List<TaskCompletionEntity>

    @Query("UPDATE task_completion SET sync_state = 'SYNCED' WHERE id IN (:ids)")
    public suspend fun markSynced(ids: List<String>): Int

    @Query("DELETE FROM task_completion WHERE id = :id")
    public suspend fun delete(id: String): Int
}
