package pl.thelpy.wear.outbox

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.core.model.SensorBatch
import pl.thelpy.wear.WearConfig
import pl.thelpy.wear.link.WireMessages
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Batches and moment marks waiting for the phone (M9 brief §4), in Room. A batch is deleted only when the phone acks
 * it ([acknowledge]); a mark when the Data Layer accepted it ([removeMark]). Retention 24 h
 * ([WearConfig.outboxRetention]): [prune] (run on every store and read of the queue) deletes older entries and
 * counts them as dropped.
 *
 * "Usuń dane z zegarka" ([clear]) starts a new generation: a batch whose window was closed before the delete is not
 * stored after it ([store]), so no data from before the delete (or with the old `deviceId`) survives it.
 */
@Suppress("TooManyFunctions") // One operation per queue action (store, read, attempt, ack, retention, status).
@Singleton
internal class BatchOutbox
    @Inject
    constructor(
        private val dao: OutboxDao,
        private val clock: Clock,
    ) {
        /** Guards [generation] together with the inserts and the delete-all. */
        private val writeLock = Mutex()

        @Volatile private var generation: Long = 0

        /**
         * Closes a window with [close] (the batch builder) and stores the batch it returns, unless the watch data was
         * deleted ([clear]) after [close] began: then the batch is dropped. `true` when a batch was stored.
         */
        suspend fun store(close: suspend () -> SensorBatch?): Boolean {
            val closedIn = generation
            val batch = close() ?: return false
            return writeLock.withLock {
                if (closedIn == generation) insertLocked(batch)
                closedIn == generation
            }
        }

        /** Stores [batch] encoded for the wire; its data began at most [WearConfig.batchWindow] before `sentAt`. */
        suspend fun enqueue(batch: SensorBatch) {
            writeLock.withLock { insertLocked(batch) }
        }

        private suspend fun insertLocked(batch: SensorBatch) {
            prune()
            dao.insertBatch(
                PendingBatch(
                    batchId = batch.batchId.toString(),
                    json = WireMessages.encodeBatch(batch),
                    windowStart = batch.sentAt.minus(WearConfig.batchWindow),
                    createdAt = clock.instant(),
                ),
            )
        }

        /** Pending batches, oldest data first. */
        suspend fun pendingBatches(): List<PendingBatch> {
            prune()
            return dao.batches()
        }

        /** Start of the oldest pending data, `null` when no batch waits. */
        suspend fun oldestWindowStart(): Instant? {
            prune()
            return dao.oldestWindowStart()
        }

        /** One more send of [batchId] (attempts + 1, last attempt now). */
        suspend fun recordAttempt(batchId: String) {
            dao.recordAttempt(batchId, clock.instant())
        }

        /** The phone stored [batchId]: deletes that batch only; `false` when it was not pending (repeated ack). */
        suspend fun acknowledge(batchId: UUID): Boolean = dao.deleteBatch(batchId.toString()) > 0

        /** Queues [mark] until it reaches the phone. */
        suspend fun enqueueMark(mark: MomentMarkEvent) {
            prune()
            dao.insertMark(
                PendingMark(id = mark.id.toString(), json = WireMessages.encodeMark(mark), createdAt = clock.instant()),
            )
        }

        /** Queued marks, oldest first. */
        suspend fun pendingMarks(): List<PendingMark> {
            prune()
            return dao.marks()
        }

        suspend fun removeMark(id: String) {
            dao.deleteMark(id)
        }

        /** Deletes what was stored more than 24 h ago and counts it as dropped. */
        suspend fun prune(): Pruned = dao.prune(cutoff = clock.instant().minus(WearConfig.outboxRetention))

        /** Queue sizes and dropped counts for the status screen (debug builds show the dropped counts). */
        fun observeStatus(): Flow<OutboxStatus> =
            combine(
                dao.observeBatchCount(),
                dao.observeMarkCount(),
                dao.observeCounter(OutboxDao.DROPPED_BATCHES),
                dao.observeCounter(OutboxDao.DROPPED_MARKS),
            ) { batches, marks, droppedBatches, droppedMarks ->
                OutboxStatus(
                    pendingBatches = batches,
                    pendingMarks = marks,
                    droppedBatches = droppedBatches ?: 0,
                    droppedMarks = droppedMarks ?: 0,
                )
            }

        /** Deletes everything ("Usuń dane z zegarka"); a batch closed before this is not stored after it. */
        suspend fun clear() {
            writeLock.withLock {
                generation++
                dao.deleteAll()
            }
        }
    }

internal data class OutboxStatus(
    val pendingBatches: Int,
    val pendingMarks: Int,
    val droppedBatches: Long,
    val droppedMarks: Long,
)
