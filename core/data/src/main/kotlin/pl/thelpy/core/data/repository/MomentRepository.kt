package pl.thelpy.core.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pl.thelpy.core.common.partOfDay
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.mapper.toEntity
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.MomentBucketDao
import pl.thelpy.core.database.dao.MomentDao
import pl.thelpy.core.database.dao.NoteContentDao
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/**
 * Stress moments. Moments (time, description, feelings) never leave the phone; creating or deleting one only
 * updates its bucket count (date × part of day × source), which the outbox uploads (SPEC §7.1).
 */
public interface MomentRepository {
    /** All moments, newest first. */
    public val moments: Flow<List<Moment>>

    public fun observeMoments(status: MomentStatus): Flow<List<Moment>>

    public fun observeMoment(id: String): Flow<Moment?>

    /** Bucket counts with `from <= date <= to` (P27 preview). */
    public fun observeBuckets(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<MomentBucket>>

    /**
     * Records a new moment to describe and counts it in its bucket. Idempotent by [id]: recording an existing id
     * returns the stored moment unchanged (watch marks may be delivered twice).
     */
    public suspend fun record(
        source: MomentSource,
        startedAt: Instant,
        detectorVersion: String? = null,
        id: String = UUID.randomUUID().toString(),
    ): Moment

    /** "Oznacz moment" on the phone: a [MomentSource.MANUAL] moment starting now. */
    public suspend fun markNow(): Moment

    /** Saves the patient's description (P16/P18); the moment becomes [MomentStatus.DESCRIBED]. */
    public suspend fun describe(
        id: String,
        description: String?,
        feelings: Set<String>,
        takeToSession: Boolean,
    )

    /** Deletes the moment, its "Weź na sesję" note items, and removes it from its bucket count. */
    public suspend fun delete(id: String)
}

internal class LocalMomentRepository
    @Inject
    constructor(
        private val database: ThelpyDatabase,
        private val momentDao: MomentDao,
        private val bucketDao: MomentBucketDao,
        private val noteContentDao: NoteContentDao,
        private val syncRequester: SyncRequester,
        private val clock: Clock,
    ) : MomentRepository {
        override val moments: Flow<List<Moment>> =
            momentDao.observeAll().map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override fun observeMoments(status: MomentStatus): Flow<List<Moment>> =
            momentDao.observeByStatus(status).map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override fun observeMoment(id: String): Flow<Moment?> =
            momentDao.observe(id).map { it?.toModel() }.distinctUntilChanged()

        override fun observeBuckets(
            from: LocalDate,
            to: LocalDate,
        ): Flow<List<MomentBucket>> =
            bucketDao.observeBetween(from, to).map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override suspend fun record(
            source: MomentSource,
            startedAt: Instant,
            detectorVersion: String?,
            id: String,
        ): Moment {
            val moment =
                Moment(
                    id = id,
                    startedAt = startedAt,
                    source = source,
                    status = MomentStatus.TO_DESCRIBE,
                    description = null,
                    feelings = emptySet(),
                    takeToSession = false,
                    detectorVersion = detectorVersion,
                )
            val inserted =
                database.withTransaction {
                    if (momentDao.get(id) != null) {
                        false
                    } else {
                        momentDao.save(moment.toEntity(), emptySet())
                        bucketDao.increment(startedAt.warsawDate(), startedAt.partOfDay(), source)
                        true
                    }
                }
            if (!inserted) return checkNotNull(momentDao.observe(id).first()).toModel()
            syncRequester.requestSync()
            return moment
        }

        override suspend fun markNow(): Moment = record(MomentSource.MANUAL, clock.instant())

        override suspend fun describe(
            id: String,
            description: String?,
            feelings: Set<String>,
            takeToSession: Boolean,
        ) {
            database.withTransaction {
                val stored = momentDao.get(id) ?: return@withTransaction
                momentDao.save(
                    stored.copy(
                        status = MomentStatus.DESCRIBED,
                        description = description?.trim()?.takeIf { it.isNotEmpty() },
                        takeToSession = takeToSession,
                    ),
                    feelings,
                )
            }
        }

        override suspend fun delete(id: String) {
            val deleted =
                database.withTransaction {
                    val stored = momentDao.get(id) ?: return@withTransaction false
                    momentDao.delete(id)
                    noteContentDao.deleteItemsForMoment(id)
                    bucketDao.decrement(stored.startedAt.warsawDate(), stored.startedAt.partOfDay(), stored.source)
                    true
                }
            if (deleted) syncRequester.requestSync()
        }
    }
