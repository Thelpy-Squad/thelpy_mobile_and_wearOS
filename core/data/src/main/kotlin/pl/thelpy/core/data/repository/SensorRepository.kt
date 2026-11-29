package pl.thelpy.core.data.repository

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.data.mapper.toEntities
import pl.thelpy.core.data.mapper.toEntity
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.data.sensing.BeatTimeline
import pl.thelpy.core.data.sensing.DetectionRange
import pl.thelpy.core.data.sensing.DetectionRequester
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.SensorBatchDao
import pl.thelpy.core.database.dao.SensorSampleDao
import pl.thelpy.core.database.dao.SensorWindowDao
import pl.thelpy.core.database.model.SensorBatchReceiptEntity
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.EdaSample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MotionSample
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensors.SensorBatchSink
import java.time.Clock
import java.time.Instant
import javax.inject.Inject

/**
 * Watch data: raw samples (kept 7 days), 60 s analysis windows and baselines. Never leaves the phone and has no
 * network path at all (SPEC §7.1, tested). Ingestion is [SensorBatchSink] (implemented by the same class) and honours
 * the P07/P29 consent "Dane z czujników": without it nothing is stored and nothing is detected (T-072).
 *
 * The watch sends its pending 60 s batches together every 5 minutes, and up to 1440 after a long disconnect, one
 * message each, oldest first (W-005). Each batch is stored once (by batch id) and only the windows it touches are
 * recomputed, so a backlog costs time linear in its length whatever the arrival order; detection requests of a burst
 * are coalesced by the requester.
 */
public interface SensorRepository {
    /** Windows with `from <= windowStart < to`, oldest first. */
    public fun observeWindows(
        from: Instant,
        to: Instant,
    ): Flow<List<SensorWindow>>

    public suspend fun windowsBetween(
        from: Instant,
        to: Instant,
    ): List<SensorWindow>

    public val latestBaseline: Flow<Baseline?>

    public suspend fun saveBaseline(baseline: Baseline)

    /** Retention (SPEC §7.3): deletes raw samples and batch receipts older than [cutoff]; returns deleted rows. */
    public suspend fun deleteRawDataBefore(cutoff: Instant): Int

    /** Raw watch samples with `from <= ts < to` as stored, oldest first. Debug export only (D-090). */
    public suspend fun rawSamplesBetween(
        from: Instant,
        to: Instant,
    ): RawSensorSamples
}

/** Raw watch samples as the phone stores them (kept 7 days, SPEC §7.3): every beat interval, EDA, motion per second. */
public data class RawSensorSamples(
    val ibi: List<IbiSample>,
    val eda: List<EdaSample>,
    val motion: List<MotionSample>,
)

@Suppress("LongParameterList") // Storage, pipeline, moments, detection, the consent, the clock and the dispatcher.
internal class LocalSensorRepository
    @Inject
    constructor(
        database: ThelpyDatabase,
        private val pipeline: SignalPipeline,
        private val momentRepository: MomentRepository,
        private val detectionRequester: DetectionRequester,
        private val settingsRepository: SettingsRepository,
        private val phoneBatteryLog: PhoneBatteryLog,
        private val clock: Clock,
        @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : SensorRepository,
        SensorBatchSink {
        private val batchDao: SensorBatchDao = database.sensorBatchDao()
        private val sampleDao: SensorSampleDao = database.sensorSampleDao()
        private val windowDao: SensorWindowDao = database.sensorWindowDao()

        override suspend fun ingest(batch: SensorBatch): Boolean {
            // Without the "Dane z czujników" consent the batch is discarded unread: no samples, no receipt, no windows,
            // no detection. It still counts as handled, so the watch drops it instead of resending it (D-036 ack
            // contract). If the consent cannot be read, nothing is stored and the watch keeps the batch.
            val consented =
                appResultOf {
                    settingsRepository.settings
                        .first()
                        .consents.sensorData
                }.getOrNull()
            if (consented != true) return consented == false
            // Beats of one watch data point share its time; spread them back over their own intervals (D-092).
            val ibi = BeatTimeline.rebuild(batch.ibi)
            val stored =
                appResultOf {
                    val inserted =
                        batchDao.ingest(
                            receipt = SensorBatchReceiptEntity(batch.batchId.toString(), receivedAt = clock.instant()),
                            ibi = ibi.toEntities(),
                            eda = batch.eda.map { it.toEntity() },
                            motion = batch.motion.map { it.toEntity() },
                        )
                    if (inserted) updateWindows(ibi) else null
                }
            // A failed detection must not make the watch resend a batch that is already stored; the next batch
            // re-runs detection over the same range anyway (MomentDetection.LOOKBACK).
            stored.getOrNull()?.let { range ->
                appResultOf { detectionRequester.requestDetection(range.from, range.until) }
            }
            // Arousal test: one phone battery reading per stored batch (nothing when the test is off).
            appResultOf { phoneBatteryLog.sample() }
            return stored.isSuccess
        }

        /**
         * Recomputes every window that overlaps the batch (and the one before it), reading the samples from Room so
         * windows spanning two batches are completed when the second one arrives, in either order. Windows are
         * upserted by start. Returns the updated range (`null` when the batch has no beats).
         */
        private suspend fun updateWindows(batchIbi: List<IbiSample>): DetectionRange? {
            if (batchIbi.isEmpty()) return null
            val length = pipeline.params.windowLength
            val from = pipeline.alignDown(batchIbi.minOf { it.ts }).minus(length)
            val until = pipeline.alignDown(batchIbi.maxOf { it.ts }).plus(length)
            // One extra window of history: the IBI cleaner needs a reference beat.
            val readFrom = from.minus(length)
            val ibi = sampleDao.ibiBetween(readFrom, until).map { it.toModel() }
            val eda = sampleDao.edaBetween(readFrom, until).map { it.toModel() }
            val motion = sampleDao.motionBetween(readFrom, until).map { it.toModel() }
            val windows = withContext(defaultDispatcher) { pipeline.windows(ibi, eda, motion, from, until) }
            windowDao.upsertWindows(windows.map { it.toEntity() })
            return DetectionRange(from, until)
        }

        /** "Oznacz moment" on the watch tile → a MANUAL moment (idempotent by event id). */
        override suspend fun mark(event: MomentMarkEvent) {
            momentRepository.record(MomentSource.MANUAL, event.ts, detectorVersion = null, id = event.id.toString())
        }

        override fun observeWindows(
            from: Instant,
            to: Instant,
        ): Flow<List<SensorWindow>> =
            windowDao.observeWindowsBetween(from, to).map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override suspend fun rawSamplesBetween(
            from: Instant,
            to: Instant,
        ): RawSensorSamples =
            RawSensorSamples(
                ibi = sampleDao.ibiBetween(from, to).map { it.toModel() },
                eda = sampleDao.edaBetween(from, to).map { it.toModel() },
                motion = sampleDao.motionBetween(from, to).map { it.toModel() },
            )

        override suspend fun windowsBetween(
            from: Instant,
            to: Instant,
        ): List<SensorWindow> = windowDao.windowsBetween(from, to).map { it.toModel() }

        override val latestBaseline: Flow<Baseline?> =
            windowDao.observeLatestBaseline().map { it?.toModel() }.distinctUntilChanged()

        override suspend fun saveBaseline(baseline: Baseline) {
            windowDao.upsertBaseline(baseline.toEntity())
        }

        override suspend fun deleteRawDataBefore(cutoff: Instant): Int =
            sampleDao.deleteRawSamplesBefore(cutoff) + batchDao.deleteReceiptsBefore(cutoff)
    }
