package pl.thelpy.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

/*
 * Sensor data (SPEC §7.3, §10). Never leaves the phone. Raw samples are kept 7 days (RetentionWorker),
 * windows and baselines for the therapy duration.
 */

@Entity(tableName = "ibi_sample")
public data class IbiSampleEntity(
    @PrimaryKey val ts: Instant,
    @ColumnInfo(name = "ibi_ms") val ibiMs: Int,
    val status: Int,
)

@Entity(tableName = "eda_sample")
public data class EdaSampleEntity(
    @PrimaryKey val ts: Instant,
    val value: Float,
)

@Entity(tableName = "motion_sample")
public data class MotionSampleEntity(
    @PrimaryKey val ts: Instant,
    val variance: Float,
)

/**
 * A 60 s analysis window (step 30 s). Metrics are nullable because a window without enough accepted beats or
 * without EDA/motion samples has no value for them; such windows are stored with `valid = false`.
 */
@Entity(tableName = "sensor_window")
public data class SensorWindowEntity(
    @PrimaryKey @ColumnInfo(name = "window_start") val windowStart: Instant,
    val rmssd: Double?,
    @ColumnInfo(name = "mean_hr") val meanHr: Double?,
    @ColumnInfo(name = "eda_level") val edaLevel: Double?,
    val motion: Double?,
    val valid: Boolean,
)

@Entity(tableName = "baseline")
public data class BaselineEntity(
    @PrimaryKey @ColumnInfo(name = "computed_at") val computedAt: Instant,
    @ColumnInfo(name = "rmssd_median") val rmssdMedian: Double,
    @ColumnInfo(name = "rmssd_mad") val rmssdMad: Double,
    @ColumnInfo(name = "hr_median") val hrMedian: Double,
    @ColumnInfo(name = "hr_mad") val hrMad: Double,
    @ColumnInfo(name = "days_of_data") val daysOfData: Int,
)

/** Idempotent batch ingestion: a batch id is stored once, together with its samples. */
@Entity(tableName = "sensor_batch_receipt")
public data class SensorBatchReceiptEntity(
    @PrimaryKey @ColumnInfo(name = "batch_id") val batchId: String,
    @ColumnInfo(name = "received_at") val receivedAt: Instant,
)
