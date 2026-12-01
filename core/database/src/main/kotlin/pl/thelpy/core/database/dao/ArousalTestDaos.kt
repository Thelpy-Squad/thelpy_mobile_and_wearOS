package pl.thelpy.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import pl.thelpy.core.database.model.ModelVerdictEntity
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.database.model.RawWatchFileTotalsRow
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant

/** Survey rows of the arousal field test. Ordered by the planned or prompted time, then by id. */
@Dao
public abstract class SurveyResponseDao {
    @Query("SELECT * FROM survey_response ORDER BY COALESCE(scheduled_at, prompted_at), id")
    public abstract fun observeAll(): Flow<List<SurveyResponseEntity>>

    @Query("SELECT * FROM survey_response ORDER BY COALESCE(scheduled_at, prompted_at), id")
    public abstract suspend fun all(): List<SurveyResponseEntity>

    @Query("SELECT * FROM survey_response WHERE id = :id")
    public abstract fun observe(id: String): Flow<SurveyResponseEntity?>

    @Query("SELECT * FROM survey_response WHERE id = :id")
    public abstract suspend fun get(id: String): SurveyResponseEntity?

    @Query("SELECT * FROM survey_response WHERE moment_id = :momentId LIMIT 1")
    public abstract suspend fun getByMoment(momentId: String): SurveyResponseEntity?

    /** Stores [row] unless its id is stored already, so the first prompt or answer keeps its values. -1 when stored. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insertIfAbsent(row: SurveyResponseEntity): Long

    /**
     * Sets both sliders of row [id]. `answered_at` is set only when it was empty, `updated_at` is always [now].
     * Returns the number of rows changed: 0 when the row does not exist.
     */
    @Query(
        "UPDATE survey_response SET arousal = :arousal, valence = :valence, " +
            "answered_at = COALESCE(answered_at, :now), updated_at = :now WHERE id = :id",
    )
    public abstract suspend fun saveAnswer(
        id: String,
        arousal: Int,
        valence: Int,
        now: Instant,
    ): Int

    /** A moment's answer: its row is created when absent, then the sliders are saved, in one transaction. */
    @Transaction
    public open suspend fun answerMoment(
        row: SurveyResponseEntity,
        arousal: Int,
        valence: Int,
        now: Instant,
    ) {
        insertIfAbsent(row)
        saveAnswer(row.id, arousal, valence, now)
    }

    /** The latest prompt time of any row (any trigger), `null` when no row was prompted. */
    @Query("SELECT MAX(prompted_at) FROM survey_response")
    public abstract suspend fun latestPromptedAt(): Instant?

    /**
     * Prompted rows of [trigger] whose scheduled time is in `[from, until)`. Counts prompts, so an unprompted row (an
     * answer without a notification) is not counted.
     */
    @Query(
        "SELECT COUNT(*) FROM survey_response WHERE trigger = :trigger AND prompted_at IS NOT NULL " +
            "AND scheduled_at >= :from AND scheduled_at < :until",
    )
    public abstract suspend fun countPrompted(
        trigger: SurveyTrigger,
        from: Instant,
        until: Instant,
    ): Int
}

/** Phone battery readings of the arousal field test. */
@Dao
public interface PhoneBatterySampleDao {
    /** Stores [sample] unless its timestamp is stored already. Returns -1 when it was. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insert(sample: PhoneBatterySampleEntity): Long

    @Query("SELECT * FROM phone_battery_sample ORDER BY ts DESC LIMIT 1")
    public suspend fun latest(): PhoneBatterySampleEntity?

    /** Samples with `from <= ts < to`, oldest first. */
    @Query("SELECT * FROM phone_battery_sample WHERE ts >= :from AND ts < :to ORDER BY ts")
    public suspend fun between(
        from: Instant,
        to: Instant,
    ): List<PhoneBatterySampleEntity>

    /** Retention (30 days): deletes the samples with `ts < cutoff`. Returns the number of rows deleted. */
    @Query("DELETE FROM phone_battery_sample WHERE ts < :cutoff")
    public suspend fun deleteBefore(cutoff: Instant): Int
}

/** Index of the raw watch files stored on the phone (the files themselves are on disk, see [path]). */
@Dao
public abstract class RawWatchFileDao {
    /** Stores the index row unless its file id is stored already. Returns -1 when it was. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public abstract suspend fun insert(file: RawWatchFileEntity): Long

    @Query("SELECT * FROM raw_watch_file WHERE file_id = :fileId")
    public abstract suspend fun get(fileId: String): RawWatchFileEntity?

    /** Rows with `from <= window_start < to`, oldest first. */
    @Query(
        "SELECT * FROM raw_watch_file WHERE window_start >= :from AND window_start < :to " +
            "ORDER BY window_start, file_id",
    )
    public abstract suspend fun between(
        from: Instant,
        to: Instant,
    ): List<RawWatchFileEntity>

    @Query("SELECT * FROM raw_watch_file ORDER BY window_start, file_id")
    public abstract suspend fun all(): List<RawWatchFileEntity>

    @Query("SELECT COUNT(*) FROM raw_watch_file")
    public abstract suspend fun count(): Int

    /** Count, total bytes and newest arrival of the rows; emits again on every insert or delete (debug menu). */
    @Query(
        "SELECT COUNT(*) AS count, COALESCE(SUM(bytes), 0) AS bytes, MAX(received_at) AS lastReceivedAt " +
            "FROM raw_watch_file",
    )
    public abstract fun observeTotals(): Flow<RawWatchFileTotalsRow>

    /** The [limit] most recently received rows, newest first; emits again on every insert or delete (debug menu). */
    @Query("SELECT * FROM raw_watch_file ORDER BY received_at DESC, file_id LIMIT :limit")
    public abstract fun observeLatestReceived(limit: Int): Flow<List<RawWatchFileEntity>>

    /** Rows with `window_start < cutoff`, oldest first. */
    @Query("SELECT * FROM raw_watch_file WHERE window_start < :cutoff ORDER BY window_start, file_id")
    public abstract suspend fun before(cutoff: Instant): List<RawWatchFileEntity>

    @Query("DELETE FROM raw_watch_file WHERE window_start < :cutoff")
    public abstract suspend fun deleteBefore(cutoff: Instant): Int

    /**
     * Retention (30 days): deletes the rows with `window_start < cutoff` and returns them, so their files can go too.
     */
    @Transaction
    public open suspend fun takeBefore(cutoff: Instant): List<RawWatchFileEntity> {
        val rows = before(cutoff)
        deleteBefore(cutoff)
        return rows
    }
}

/** Verdicts of the watch model, keyed by their window end `t` (oldest first in every read). */
@Dao
public interface ModelVerdictDao {
    /**
     * Stores [rows] unless their `t` is stored already: the first verdict of a window keeps its values, a resend is
     * ignored. Returns one id per row, -1 for the ones ignored.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public suspend fun insertAll(rows: List<ModelVerdictEntity>): List<Long>

    /** Rows with `t >= from`; emits again on every insert or delete (debug menu). */
    @Query("SELECT * FROM model_verdict WHERE t >= :from ORDER BY t")
    public fun observeFrom(from: Instant): Flow<List<ModelVerdictEntity>>

    /** The newest row (by `t`); emits again on every insert or delete (debug menu). */
    @Query("SELECT * FROM model_verdict ORDER BY t DESC LIMIT 1")
    public fun observeLatest(): Flow<ModelVerdictEntity?>

    @Query("SELECT * FROM model_verdict ORDER BY t DESC LIMIT 1")
    public suspend fun latest(): ModelVerdictEntity?

    /** Rows with `from <= t < until`. */
    @Query("SELECT * FROM model_verdict WHERE t >= :from AND t < :until ORDER BY t")
    public suspend fun between(
        from: Instant,
        until: Instant,
    ): List<ModelVerdictEntity>

    /** Retention (30 days): deletes the rows with `t < cutoff`. Returns the number of rows deleted. */
    @Query("DELETE FROM model_verdict WHERE t < :cutoff")
    public suspend fun deleteBefore(cutoff: Instant): Int
}
