package pl.thelpy.core.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.ArousalTestEnabled
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.data.mapper.toEntity
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.ModelVerdictDao
import pl.thelpy.core.database.dao.MomentDao
import pl.thelpy.core.database.dao.PhoneBatterySampleDao
import pl.thelpy.core.database.dao.RawWatchFileDao
import pl.thelpy.core.database.dao.SurveyResponseDao
import pl.thelpy.core.database.model.PhoneBatterySampleEntity
import pl.thelpy.core.database.model.SurveyResponseEntity
import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.RawWatchFileTotals
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Arousal field test (branch `feat/arousal-test`): survey answers and prompts, the watch model's verdicts, the phone
 * battery log and the retention of raw watch files. Local only (SPEC §7.1). Writes do nothing while [enabled] is
 * `false`, so with the flag off the app behaves as before. Rows are created from the injected `Clock`; sliders take
 * 0–100, anything else is rejected.
 */
@Suppress("TooManyFunctions") // One method per use of the test: prompts, answers, battery, files, retention.
public interface ArousalTestRepository {
    /** The test is on (debug builds: `BuildConfig.AROUSAL_TEST`). */
    public val enabled: Boolean

    /** The survey row with [id] (`random-…` or `moment-<id>`); emits again when it is answered. */
    public fun observeResponse(id: String): Flow<SurveyResponse?>

    /** The survey row about the moment [momentId] (ALERT or MANUAL), if there is one. */
    public suspend fun responseForMoment(momentId: String): SurveyResponse?

    /**
     * ALERT prompt shown for a moment (called by DetectionOrchestrator). Inserts `moment-<id>` row if absent:
     * trigger ALERT, moment_id, scheduled_at = moment start, prompted_at = now. No-op when disabled.
     */
    public suspend fun onAlertPrompted(
        momentId: String,
        momentStartedAt: Instant,
    )

    /** RANDOM prompt posted: inserts `random-...` row (scheduled_at, prompted_at = now) if absent; returns its id. */
    public suspend fun onRandomPrompted(
        id: String,
        scheduledAt: Instant,
    ): String

    /**
     * Save sliders for a moment. Row `moment-<id>`: if absent insert with trigger = ALERT when the moment's source is
     * WATCH, else MANUAL; scheduled_at = moment start (when the moment is known), prompted_at = null. Sets
     * arousal/valence, answered_at (only if it was null) and updated_at = now.
     */
    public suspend fun answerForMoment(
        momentId: String,
        arousal: Int,
        valence: Int,
    )

    /** Save sliders for a RANDOM row (must exist; no-op otherwise). Same answered_at/updated_at rule. */
    public suspend fun answer(
        id: String,
        arousal: Int,
        valence: Int,
    )

    /** Every survey row, in planned or prompted order (export). */
    public suspend fun allResponses(): List<SurveyResponse>

    /** Stores a battery reading taken now, when [shouldStoreBattery] says so. */
    public suspend fun recordBattery(
        level: Int,
        charging: Boolean,
    )

    /** Battery readings with `from <= ts < until`, oldest first. */
    public suspend fun batteryBetween(
        from: Instant,
        until: Instant,
    ): List<BatterySample>

    /** Raw watch files with `from <= windowStart < until`, oldest first. */
    public suspend fun rawFilesBetween(
        from: Instant,
        until: Instant,
    ): List<RawWatchFile>

    /** Totals of the stored raw watch files; emits again on every store or delete (debug menu). */
    public fun observeRawFileTotals(): Flow<RawWatchFileTotals>

    /** The [limit] most recently received raw watch files, newest first; emits again on every store or delete. */
    public fun observeLatestRawFiles(limit: Int): Flow<List<RawWatchFile>>

    /**
     * Stores watch model verdicts, insert-or-ignore by `t` (a resent verdict keeps its first values). Returns the `t`
     * of every verdict that is now handled, for the watch's ack: stored now or earlier, or discarded because the
     * sensor-data consent is off (like raw files and batches: the watch may then drop them). Empty when the test is off
     * (no ack). An unreadable consent or a database failure throws: nothing is acked and the watch resends.
     */
    public suspend fun storeVerdicts(verdicts: List<ModelVerdict>): List<Instant>

    /** Verdicts with `t >= from`, oldest first; emits again on every store or delete (debug menu). */
    public fun observeVerdictsFrom(from: Instant): Flow<List<ModelVerdict>>

    /** The newest verdict (by `t`), `null` when none; emits again on every store or delete. */
    public fun observeLatestVerdict(): Flow<ModelVerdict?>

    /** The newest verdict (by `t`), `null` when none. */
    public suspend fun latestVerdict(): ModelVerdict?

    /** Verdicts with `from <= t < until`, oldest first (filters, export). */
    public suspend fun verdictsBetween(
        from: Instant,
        until: Instant,
    ): List<ModelVerdict>

    /**
     * MODEL prompt posted for the verdict at [t]: inserts row `model-<t epoch ms>` (trigger MODEL, moment_id null,
     * scheduled_at = t, prompted_at = now) when absent. `true` only when the row was inserted now (one row per t);
     * `false` when it existed or the test is off.
     */
    public suspend fun onModelPrompted(t: Instant): Boolean

    /** The latest `prompted_at` of any survey row (any trigger), `null` when none. */
    public suspend fun lastPromptedAt(): Instant?

    /** MODEL rows with a prompt whose scheduled_at (the verdict's t) is in `[from, until)`. */
    public suspend fun modelPromptsBetween(
        from: Instant,
        until: Instant,
    ): Int

    /**
     * Retention (30 days, `RetentionWorker`): deletes the battery readings, the model verdicts and the raw watch files
     * (rows and files on disk) older than [cutoff]. A missing file is ignored. Also deletes the raw files no row points
     * to (and `.part` leftovers) older than [ORPHAN_AGE]. Returns the number of rows and orphan files deleted. Survey
     * rows are kept.
     */
    public suspend fun deleteDataBefore(cutoff: Instant): Int
}

/**
 * Stores what the arousal test writes; [enabled] comes from the `@ArousalTestEnabled` flag
 * (`BuildConfig.AROUSAL_TEST`). The battery writes are serialised, so two sampling paths at once cannot both store
 * the same change.
 */
@Singleton
@Suppress("TooManyFunctions") // One method per use of the test: prompts, answers, battery, files, retention.
internal class LocalArousalTestRepository
    @Inject
    constructor(
        @ApplicationContext context: Context,
        database: ThelpyDatabase,
        private val settingsRepository: SettingsRepository,
        @param:ArousalTestEnabled private val isEnabled: Boolean,
        private val clock: Clock,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ArousalTestRepository {
        private val surveys: SurveyResponseDao = database.surveyResponseDao()
        private val batteries: PhoneBatterySampleDao = database.phoneBatterySampleDao()
        private val rawFiles: RawWatchFileDao = database.rawWatchFileDao()
        private val modelVerdicts: ModelVerdictDao = database.modelVerdictDao()
        private val moments: MomentDao = database.momentDao()
        private val rawDir = File(context.filesDir, RawWatchFileStore.DIR_NAME)
        private val batteryLock = Mutex()

        override val enabled: Boolean get() = isEnabled

        override fun observeResponse(id: String): Flow<SurveyResponse?> = surveys.observe(id).map { it?.toModel() }

        override suspend fun responseForMoment(momentId: String): SurveyResponse? =
            surveys.getByMoment(momentId)?.toModel()

        override suspend fun onAlertPrompted(
            momentId: String,
            momentStartedAt: Instant,
        ) {
            if (!enabled) return
            surveys.insertIfAbsent(
                unanswered(
                    id = momentRowId(momentId),
                    trigger = SurveyTrigger.ALERT,
                    momentId = momentId,
                    scheduledAt = momentStartedAt,
                    promptedAt = clock.instant(),
                ),
            )
        }

        override suspend fun onRandomPrompted(
            id: String,
            scheduledAt: Instant,
        ): String {
            if (enabled) {
                surveys.insertIfAbsent(
                    unanswered(
                        id = id,
                        trigger = SurveyTrigger.RANDOM,
                        momentId = null,
                        scheduledAt = scheduledAt,
                        promptedAt = clock.instant(),
                    ),
                )
            }
            return id
        }

        override suspend fun answerForMoment(
            momentId: String,
            arousal: Int,
            valence: Int,
        ) {
            requireSliders(arousal, valence)
            if (!enabled) return
            val moment = moments.get(momentId)
            val trigger = if (moment?.source == MomentSource.WATCH) SurveyTrigger.ALERT else SurveyTrigger.MANUAL
            surveys.answerMoment(
                row =
                    unanswered(
                        id = momentRowId(momentId),
                        trigger = trigger,
                        momentId = momentId,
                        scheduledAt = moment?.startedAt,
                        promptedAt = null,
                    ),
                arousal = arousal,
                valence = valence,
                now = clock.instant(),
            )
        }

        override suspend fun answer(
            id: String,
            arousal: Int,
            valence: Int,
        ) {
            requireSliders(arousal, valence)
            if (enabled) surveys.saveAnswer(id, arousal, valence, clock.instant())
        }

        override suspend fun allResponses(): List<SurveyResponse> = surveys.all().map { it.toModel() }

        override suspend fun recordBattery(
            level: Int,
            charging: Boolean,
        ) {
            require(level in PERCENT) { "Battery level is 0..100" }
            if (!enabled) return
            batteryLock.withLock {
                val now = clock.instant()
                if (shouldStoreBattery(batteries.latest()?.toModel(), now, level, charging)) {
                    batteries.insert(PhoneBatterySampleEntity(ts = now, level = level, charging = charging))
                }
            }
        }

        override suspend fun batteryBetween(
            from: Instant,
            until: Instant,
        ): List<BatterySample> = batteries.between(from, until).map { it.toModel() }

        override suspend fun rawFilesBetween(
            from: Instant,
            until: Instant,
        ): List<RawWatchFile> = rawFiles.between(from, until).map { it.toModel() }

        override fun observeRawFileTotals(): Flow<RawWatchFileTotals> = rawFiles.observeTotals().map { it.toModel() }

        override fun observeLatestRawFiles(limit: Int): Flow<List<RawWatchFile>> =
            rawFiles.observeLatestReceived(limit).map { files -> files.map { it.toModel() } }

        override suspend fun storeVerdicts(verdicts: List<ModelVerdict>): List<Instant> {
            if (!enabled || verdicts.isEmpty()) return emptyList()
            val handled = verdicts.map { it.t }.distinct()
            val consented =
                settingsRepository.settings
                    .first()
                    .consents.sensorData
            // Without the consent the verdicts are discarded, as raw files are; the watch may then drop them.
            if (consented) {
                // The phone's clock at storing, whatever the caller passed as receivedAt.
                val now = clock.instant()
                modelVerdicts.insertAll(verdicts.map { it.copy(receivedAt = now).toEntity() })
            }
            return handled
        }

        override fun observeVerdictsFrom(from: Instant): Flow<List<ModelVerdict>> =
            modelVerdicts.observeFrom(from).map { rows -> rows.map { it.toModel() } }

        override fun observeLatestVerdict(): Flow<ModelVerdict?> = modelVerdicts.observeLatest().map { it?.toModel() }

        override suspend fun latestVerdict(): ModelVerdict? = modelVerdicts.latest()?.toModel()

        override suspend fun verdictsBetween(
            from: Instant,
            until: Instant,
        ): List<ModelVerdict> = modelVerdicts.between(from, until).map { it.toModel() }

        override suspend fun onModelPrompted(t: Instant): Boolean {
            if (!enabled) return false
            return surveys.insertIfAbsent(
                unanswered(
                    id = modelRowId(t),
                    trigger = SurveyTrigger.MODEL,
                    momentId = null,
                    scheduledAt = t,
                    promptedAt = clock.instant(),
                ),
            ) != -1L
        }

        override suspend fun lastPromptedAt(): Instant? = surveys.latestPromptedAt()

        override suspend fun modelPromptsBetween(
            from: Instant,
            until: Instant,
        ): Int = surveys.countPrompted(SurveyTrigger.MODEL, from, until)

        override suspend fun deleteDataBefore(cutoff: Instant): Int {
            if (!enabled) return 0
            val files = rawFiles.takeBefore(cutoff)
            withContext(ioDispatcher) { files.forEach { File(it.path).delete() } }
            return batteries.deleteBefore(cutoff) +
                modelVerdicts.deleteBefore(cutoff) +
                files.size +
                deleteOrphanRawFiles()
        }

        /**
         * Deletes the raw files no index row points to, and the `.part` files left by a failed store, when they are
         * older than [ORPHAN_AGE]: a younger one may still be being stored. Returns how many were deleted.
         */
        private suspend fun deleteOrphanRawFiles(): Int {
            val indexed = rawFiles.all().map { it.path }.toSet()
            val staleBefore = clock.millis() - ORPHAN_AGE.toMillis()
            return withContext(ioDispatcher) {
                rawDir
                    .listFiles()
                    .orEmpty()
                    .filter { isOrphan(it, indexed) && it.lastModified() < staleBefore }
                    .count { it.delete() }
            }
        }

        private fun isOrphan(
            file: File,
            indexed: Set<String>,
        ): Boolean =
            file.name.endsWith(RawWatchFileStore.PART_SUFFIX) ||
                (file.name.endsWith(RawWatchFileStore.SUFFIX) && file.absolutePath !in indexed)

        private fun unanswered(
            id: String,
            trigger: SurveyTrigger,
            momentId: String?,
            scheduledAt: Instant?,
            promptedAt: Instant?,
        ): SurveyResponseEntity =
            SurveyResponseEntity(
                id = id,
                trigger = trigger,
                momentId = momentId,
                scheduledAt = scheduledAt,
                promptedAt = promptedAt,
                answeredAt = null,
                updatedAt = null,
                arousal = null,
                valence = null,
            )

        private fun requireSliders(
            arousal: Int,
            valence: Int,
        ) {
            require(arousal in PERCENT && valence in PERCENT) { "Sliders take values 0..100" }
        }

        private companion object {
            val PERCENT: IntRange = 0..100
        }
    }

/** The survey row id of a moment: `moment-<moment id>` (one row per moment). */
internal fun momentRowId(momentId: String): String = "moment-$momentId"

/** The survey row id of a watch model verdict: `model-<t epoch ms>` (one row per verdict window). */
internal fun modelRowId(t: Instant): String = "model-${t.toEpochMilli()}"

/** A battery reading is stored when it is the first one, when level or charging changed, or a minute has passed. */
internal val BATTERY_HEARTBEAT: Duration = Duration.ofSeconds(60)

/** A raw file or `.part` file with no index row is an orphan of a crash or a race; retention deletes it after this. */
internal val ORPHAN_AGE: Duration = Duration.ofHours(1)

/** Whether a reading is stored, given the latest stored one (`null` = none yet). Pure, so the rule is tested alone. */
internal fun shouldStoreBattery(
    latest: BatterySample?,
    now: Instant,
    level: Int,
    charging: Boolean,
): Boolean =
    latest == null ||
        latest.level != level ||
        latest.charging != charging ||
        Duration.between(latest.ts, now) >= BATTERY_HEARTBEAT

/**
 * Delete-all (P31): removes the raw watch files from disk through [RawWatchFileStore.eraseAll], which waits for a
 * store in progress and takes the orphans too. Erasers run before the database is cleared, so the index rows are
 * still there when it runs (`SessionRepository`).
 */
internal class ArousalTestFileEraser
    @Inject
    constructor(
        private val store: RawWatchFileStore,
    ) : LocalDataEraser {
        override suspend fun erase() {
            store.eraseAll()
        }
    }
