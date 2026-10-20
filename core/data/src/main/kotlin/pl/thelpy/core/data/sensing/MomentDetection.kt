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
 * Turns analysis windows into [MomentSource.WATCH] moments (SPEC §10.3 step 4): runs the bound [StressDetector] over
 * the windows of the last [LOOKBACK] before `until` against the latest baseline and records every new candidate.
 *
 * Without a baseline nothing is detected. Rate limiting, quiet hours, the learning period and notifications are
 * added on top of this by T-063; this class only decides *which* moments exist.
 *
 * Deduplication across calls (the detector sees overlapping ranges): a moment's id is derived from the detector
 * version and the candidate start, so recording the same episode twice is a no-op ([MomentRepository.record] is
 * idempotent by id). A candidate starting at the very first window of the range may be the tail of an episode that
 * began earlier; it is skipped because an earlier call (whose range covered the whole episode) already saw it.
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

        /** Detects over windows starting before [until]; returns only the moments created by this call. */
        suspend fun detect(until: Instant): List<Moment> {
            val baseline = windowDao.latestBaseline()?.toModel() ?: return emptyList()
            val from = pipeline.alignDown(until.minus(LOOKBACK))
            val windows = windowDao.windowsBetween(from, until).map { it.toModel() }
            val earliestComplete = from.plus(pipeline.params.windowStep)
            val candidates =
                if (windows.isEmpty()) {
                    emptyList()
                } else {
                    withContext(defaultDispatcher) { detector.detect(windows, baseline) }
                        .filter { !it.startedAt.isBefore(earliestComplete) }
                }
            return candidates.mapNotNull { candidate -> recordIfNew(candidate) }
        }

        private suspend fun recordIfNew(candidate: MomentCandidate): Moment? {
            val id = momentId(candidate)
            if (momentDao.get(id) != null) return null
            return momentRepository.record(
                source = MomentSource.WATCH,
                startedAt = candidate.startedAt,
                detectorVersion = candidate.detectorVersion,
                id = id,
            )
        }

        companion object {
            /** How far back each call looks; longer than any episode we expect, short enough to stay cheap. */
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
 * stored). [InlineDetectionRequester] runs it right away; T-063 swaps the binding for the worker with rate limiting.
 */
internal fun interface DetectionRequester {
    /** Windows starting before [until] changed. */
    suspend fun requestDetection(until: Instant)
}

internal class InlineDetectionRequester
    @Inject
    constructor(
        private val detection: MomentDetection,
    ) : DetectionRequester {
        override suspend fun requestDetection(until: Instant) {
            detection.detect(until)
        }
    }
