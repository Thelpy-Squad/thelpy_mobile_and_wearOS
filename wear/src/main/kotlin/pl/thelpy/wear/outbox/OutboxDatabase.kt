package pl.thelpy.wear.outbox

import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.time.Instant

/**
 * The watch's only storage of sensor data (M9 brief §4): batches and moment marks waiting for the phone. Batches stay
 * until the phone acks them, marks until they are handed to the Data Layer; anything older than 24 h is deleted
 * (`BatchOutbox`). Not backed up (manifest), deleted with "Usuń dane z zegarka" (W-011/W-012).
 */
@Database(
    entities = [PendingBatch::class, PendingMark::class, OutboxCounter::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(OutboxConverters::class)
internal abstract class OutboxDatabase : RoomDatabase() {
    abstract fun outboxDao(): OutboxDao

    companion object {
        const val NAME: String = "thelpy-outbox.db"
    }
}

/**
 * A closed 60 s batch, already encoded ([json] = the exact `/thelpy/sensor-batch` payload). [windowStart] is when its
 * data began (the flush policy's age), [createdAt] when it was stored (retention); [attempts] and [lastAttemptAt]
 * count the sends without an ack so far.
 */
@Entity(
    tableName = "pending_batch",
    indices = [Index(value = ["window_start"]), Index(value = ["created_at"])],
)
internal data class PendingBatch(
    @PrimaryKey @ColumnInfo(name = "batch_id") val batchId: String,
    val json: String,
    @ColumnInfo(name = "window_start") val windowStart: Instant,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    val attempts: Int = 0,
    @ColumnInfo(name = "last_attempt_at") val lastAttemptAt: Instant? = null,
)

/** A moment mark not yet handed to the phone ([json] = the `/thelpy/moment-mark` payload). */
@Entity(tableName = "pending_mark", indices = [Index(value = ["created_at"])])
internal data class PendingMark(
    @PrimaryKey val id: String,
    val json: String,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
)

/** Named counters of the outbox (dropped batches and marks, shown in the debug status). */
@Entity(tableName = "outbox_counter")
internal data class OutboxCounter(
    @PrimaryKey val name: String,
    val value: Long,
)

/** Instants as epoch milliseconds. */
internal class OutboxConverters {
    @TypeConverter
    fun toEpochMillis(instant: Instant?): Long? = instant?.toEpochMilli()

    @TypeConverter
    fun fromEpochMillis(millis: Long?): Instant? = millis?.let(Instant::ofEpochMilli)
}
