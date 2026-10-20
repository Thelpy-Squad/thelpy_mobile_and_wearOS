package pl.thelpy.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import pl.thelpy.core.model.TaskKind
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Outbox state of rows that are uploaded (task completions, moment buckets). */
public enum class SyncState { PENDING, SYNCED }

/** The whole `GET /patient/config` response as JSON (single row, [id] = [SINGLE_ROW_ID]). */
@Entity(tableName = "config_cache")
public data class ConfigCacheEntity(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val version: Int,
    val json: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Instant,
) {
    public companion object {
        public const val SINGLE_ROW_ID: Int = 1
    }
}

/** Homework definition from the server; the table is replaced on every refresh. */
@Entity(tableName = "task")
public data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val kind: TaskKind,
    @ColumnInfo(name = "days_of_week") val daysOfWeek: Set<DayOfWeek>,
    @ColumnInfo(name = "due_date") val dueDate: LocalDate?,
    @ColumnInfo(name = "reminder_time") val reminderTime: LocalTime?,
    val active: Boolean,
)

/**
 * A completion recorded on the phone (outbox). No foreign key to [TaskEntity]: tasks are replaced on refresh and
 * completions must survive that.
 */
@Entity(
    tableName = "task_completion",
    indices = [Index("task_id", "date"), Index("sync_state")],
)
public data class TaskCompletionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "task_id") val taskId: String,
    val date: LocalDate,
    val note: String?,
    @ColumnInfo(name = "sync_state") val syncState: SyncState = SyncState.PENDING,
)
