package pl.thelpy.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import java.time.Instant
import java.time.LocalDate

/** A stress moment. Local only (only [MomentBucketEntity] counts are uploaded). */
@Entity(tableName = "moment", indices = [Index("started_at"), Index("status")])
public data class MomentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "started_at") val startedAt: Instant,
    val source: MomentSource,
    val status: MomentStatus,
    val description: String?,
    @ColumnInfo(name = "take_to_session") val takeToSession: Boolean,
    @ColumnInfo(name = "detector_version") val detectorVersion: String?,
)

@Entity(
    tableName = "moment_feeling",
    primaryKeys = ["moment_id", "feeling"],
    foreignKeys = [
        ForeignKey(
            entity = MomentEntity::class,
            parentColumns = ["id"],
            childColumns = ["moment_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
public data class MomentFeelingEntity(
    @ColumnInfo(name = "moment_id") val momentId: String,
    val feeling: String,
)

public data class MomentWithFeelings(
    @Embedded val moment: MomentEntity,
    @Relation(parentColumn = "id", entityColumn = "moment_id")
    val feelings: List<MomentFeelingEntity>,
)

/** The only moment data that leaves the phone: date × part of day × source → count (outbox). */
@Entity(
    tableName = "moment_bucket",
    primaryKeys = ["date", "part_of_day", "source"],
    indices = [Index("sync_state")],
)
public data class MomentBucketEntity(
    val date: LocalDate,
    @ColumnInfo(name = "part_of_day") val partOfDay: PartOfDay,
    val source: MomentSource,
    val count: Int,
    @ColumnInfo(name = "sync_state") val syncState: SyncState = SyncState.PENDING,
)
