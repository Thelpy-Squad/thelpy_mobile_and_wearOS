package pl.thelpy.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import java.time.Instant
import java.time.LocalDate

/** Daily wellbeing rating. Local only. */
@Entity(tableName = "rating")
public data class RatingEntity(
    @PrimaryKey val date: LocalDate,
    val face: Int,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

@Entity(
    tableName = "rating_feeling",
    primaryKeys = ["date", "feeling"],
    foreignKeys = [
        ForeignKey(
            entity = RatingEntity::class,
            parentColumns = ["date"],
            childColumns = ["date"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
public data class RatingFeelingEntity(
    val date: LocalDate,
    /** Key from `Feelings`. */
    val feeling: String,
)

public data class RatingWithFeelings(
    @Embedded val rating: RatingEntity,
    @Relation(parentColumn = "date", entityColumn = "date")
    val feelings: List<RatingFeelingEntity>,
)

/** How the note of a cycle is shared on session day (P25). */
public enum class ShareMode { NONE, SHARED, AT_SESSION, PRIVATE }

/** One notes cycle (between two sessions). Exactly one cycle has `archived_at = NULL` (the active one). */
@Entity(tableName = "note_cycle", indices = [Index("archived_at")])
public data class NoteCycleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String?,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
    @ColumnInfo(name = "archived_at") val archivedAt: Instant? = null,
    @ColumnInfo(name = "share_mode") val shareMode: ShareMode = ShareMode.NONE,
    @ColumnInfo(name = "shared_at") val sharedAt: Instant? = null,
)

@Entity(
    tableName = "note_section",
    primaryKeys = ["cycle_id", "section_key"],
    foreignKeys = [
        ForeignKey(
            entity = NoteCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
public data class NoteSectionEntity(
    @ColumnInfo(name = "cycle_id") val cycleId: String,
    @ColumnInfo(name = "section_key") val sectionKey: String,
    val title: String,
    val text: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
)

/** A "Weź na sesję" item: a moment or a feeling the patient wants to talk about. */
@Entity(
    tableName = "note_item",
    indices = [Index("cycle_id"), Index("moment_id")],
    foreignKeys = [
        ForeignKey(
            entity = NoteCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycle_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
public data class NoteItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "cycle_id") val cycleId: String,
    @ColumnInfo(name = "moment_id") val momentId: String?,
    val feeling: String?,
    val label: String,
    @ColumnInfo(name = "added_at") val addedAt: Instant,
)
