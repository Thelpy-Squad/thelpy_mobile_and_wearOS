package pl.thelpy.core.data.sensing

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.MomentDao
import pl.thelpy.core.database.dao.SensorWindowDao
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.sensing.SignalPipeline
import pl.thelpy.core.sensing.StressDetector
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/**
 * Turns analysis windows into [MomentSource.WATCH] moment candidates (SPEC §10.3 step 4): runs the bound
 * [StressDetector] over the windows from [LOOKBACK] before the first changed window up to `until`, against the latest
 * baseline. One call covers a whole watch flush (5 batches) or a backlog (up to 1440 batches after a long disconnect)
 * in a single pass over its windows (W-005); candidates come back in window order.
 *
 * Without a baseline nothing is detected. This class only decides *which* episodes exist; whether one becomes a moment
 * and whether it asks the patient (cooldown, daily limit, quiet hours, only-record, learning period) is decided by
 * [DetectionOrchestrator] (T-063).
 *
 * Deduplication across calls (the detector sees overlapping ranges): a moment's id is derived from the detector
 * version and the candidate start, so an episode that is already stored is never returned again ([record] is
 * idempotent by id as well). A candidate starting at the very first window of the range may be the tail of an episode
 * that began earlier; it is skipped because an earlier call (whose range covered the whole episode) already saw it.
 */
internal class MomentDetection
    @Inject
    constructor(
        database: ThelpyDatabase,
        private val detector: StressDetector,
        private val pipeline: SignalPipeline,
        private val momentRepository: MomentRepository,
        @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) {
        private val windowDao: SensorWindowDao = database.sensorWindowDao()
        private val momentDao: MomentDao = database.momentDao()

        /**
         * Candidates over windows starting before [until] that are not stored yet, oldest first. [changedFrom] is the
         * start of the oldest window that changed (defaults to [until]: only the last [LOOKBACK] is looked at).
         */
        suspend fun newCandidates(
            until: Instant,
            changedFrom: Instant = until,
        ): List<MomentCandidate> {
            val baseline = windowDao.latestBaseline()?.toModel() ?: return emptyList()
            val from = pipeline.alignDown(minOf(changedFrom, until).minus(LOOKBACK))
            val windows = windowDao.windowsBetween(from, until).map { it.toModel() }
            val earliestComplete = from.plus(pipeline.params.windowStep)
            val candidates =
                if (windows.isEmpty()) {
                    emptyList()
                } else {
                    withContext(
                        defaultDispatcher,
                    ) { detector.detect(windows, baseline) }
                }
            return candidates
                .filter { !it.startedAt.isBefore(earliestComplete) }
                .filter { momentDao.get(momentId(it)) == null }
                .sortedBy { it.startedAt }
        }

        /** Stores [candidate] as a WATCH moment "Do opisu" (counted in its bucket); idempotent by its stable id. */
        suspend fun record(candidate: MomentCandidate): Moment =
            momentRepository.record(
                source = MomentSource.WATCH,
                startedAt = candidate.startedAt,
                detectorVersion = candidate.detectorVersion,
                id = momentId(candidate),
            )

        /** Records every new candidate without any rate limiting (tests of the detection itself). */
        suspend fun detect(
            until: Instant,
            changedFrom: Instant = until,
        ): List<Moment> = newCandidates(until, changedFrom).map { record(it) }

        companion object {
            /**
             * How far before the first changed window each call looks; longer than any episode we expect, short enough
             * to stay cheap.
             */
            val LOOKBACK: Duration = Duration.ofHours(2)

            /** Stable id of a detected episode (same detector version and start ⇒ same moment). */
            fun momentId(candidate: MomentCandidate): String =
                UUID
                    .nameUUIDFromBytes("watch:${candidate.detectorVersion}:${candidate.startedAt}".toByteArray())
                    .toString()
        }
    }

/**
 * Asks for stress detection after new windows were stored (SPEC §11: `DetectionWorker` after a sensor batch is
 * stored). Bound to [pl.thelpy.core.data.work.WorkManagerDetectionRequester], which coalesces the requests of a
 * burst into one run; tests pass a lambda.
 */
internal fun interface DetectionRequester {
    /** Windows starting in `[from, until)` changed. */
    suspend fun requestDetection(
        from: Instant,
        until: Instant,
    )
}

/** Windows starting in `[from, until)` changed and need detection. */
internal data class DetectionRange(
    val from: Instant,
    val until: Instant,
) {
    /** The smallest range covering both. */
    fun union(other: DetectionRange): DetectionRange =
        DetectionRange(minOf(from, other.from), maxOf(until, other.until))
}
