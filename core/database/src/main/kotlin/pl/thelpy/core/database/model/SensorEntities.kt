package pl.thelpy.core.database.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

/*
 * Sensor data (SPEC §7.3, §10). Never leaves the phone. Raw samples are kept 7 days (RetentionWorker),
 * windows and baselines for the therapy duration.
 */

/**
 * One inter-beat interval. The watch gives every IBI of one heart-rate data point (0–4 of them) the data point's
 * timestamp, so the key is `(ts, seq)`: [seq] is the IBI's position among the samples with the same [ts] in its
 * batch, and reading `ORDER BY ts, seq` restores the watch's order (W-005, schema version 2).
 */
@Entity(tableName = "ibi_sample", primaryKeys = ["ts", "seq"])
public data class IbiSampleEntity(
    val ts: Instant,
    @ColumnInfo(name = "ibi_ms") val ibiMs: Int,
    val status: Int,
    val seq: Int = 0,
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
