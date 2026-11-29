package pl.thelpy.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant

/*
 * Arousal field test (branch `feat/arousal-test`, schema versions 3 and 4). Local only; see `:core:model`
 * ArousalTest.kt.
 */

/**
 * One survey row: a random prompt, a model prompt (MODEL), or the answer about a moment (ALERT, MANUAL). Kept with the
 * moments.
 */
@Entity(tableName = "survey_response", indices = [Index("moment_id")])
public data class SurveyResponseEntity(
    @PrimaryKey val id: String,
    val trigger: SurveyTrigger,
    @ColumnInfo(name = "moment_id") val momentId: String?,
    @ColumnInfo(name = "scheduled_at") val scheduledAt: Instant?,
    @ColumnInfo(name = "prompted_at") val promptedAt: Instant?,
    @ColumnInfo(name = "answered_at") val answeredAt: Instant?,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant?,
    val arousal: Int?,
    val valence: Int?,
)

/** One phone battery reading, sampled at most once a minute while the app is awake (see `ArousalTestRepository`). */
@Entity(tableName = "phone_battery_sample")
public data class PhoneBatterySampleEntity(
    @PrimaryKey val ts: Instant,
    val level: Int,
    val charging: Boolean,
)

/** Index of a raw watch file stored on the phone. The file itself lives at [path]; the row is deleted with it. */
@Entity(tableName = "raw_watch_file", indices = [Index("window_start")])
public data class RawWatchFileEntity(
    @PrimaryKey @ColumnInfo(name = "file_id") val fileId: String,
    @ColumnInfo(name = "window_start") val windowStart: Instant,
    @ColumnInfo(name = "received_at") val receivedAt: Instant,
    @ColumnInfo(name = "source_node") val sourceNode: String,
    val bytes: Long,
    val path: String,
)

/**
 * One verdict of the watch model, keyed by its window end [t]: a resent verdict is ignored by the insert (see
 * `ModelVerdictDao.insertAll`). Columns mirror `ModelVerdict` in `:core:model`; [hrBpm] is null for the verdicts
 * stored before schema 5 (`ThelpyMigrations.MIGRATION_4_5`) and for a window without a valid beat.
 */
@Entity(tableName = "model_verdict")
public data class ModelVerdictEntity(
    @PrimaryKey val t: Instant,
    val probability: Double?,
    val fired: Boolean,
    val worn: Boolean,
    @ColumnInfo(name = "on_wrist") val onWrist: Boolean,
    val imputed: Int,
    val motion: Double?,
    @ColumnInfo(name = "model_id") val modelId: String,
    @ColumnInfo(name = "model_version") val modelVersion: String,
    @ColumnInfo(name = "compute_ms") val computeMs: Int?,
    @ColumnInfo(name = "received_at") val receivedAt: Instant,
    @ColumnInfo(name = "hr_bpm") val hrBpm: Double?,
)

/**
 * Totals of the raw watch file index (a query result, not a table): [count] rows, their [bytes] and the newest
 * [lastReceivedAt] (`null` when there are none). See `RawWatchFileDao.observeTotals`.
 */
public data class RawWatchFileTotalsRow(
    val count: Int,
    val bytes: Long,
    val lastReceivedAt: Instant?,
)
