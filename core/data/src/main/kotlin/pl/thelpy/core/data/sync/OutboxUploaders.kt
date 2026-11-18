package pl.thelpy.core.data.sync

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.common.weekStart
import pl.thelpy.core.database.dao.MomentBucketDao
import pl.thelpy.core.database.dao.TaskCompletionDao
import pl.thelpy.core.database.model.MomentBucketEntity
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.datastore.SettingsStore
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.network.error.requireSuccess
import pl.thelpy.core.network.generated.api.MomentsApi
import pl.thelpy.core.network.generated.api.TasksApi
import pl.thelpy.core.network.generated.model.MomentStatsRequest
import pl.thelpy.core.network.generated.model.TaskCompletion
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import pl.thelpy.core.network.generated.model.MomentBucket as MomentBucketDto
import pl.thelpy.core.network.generated.model.MomentSource as MomentSourceDto
import pl.thelpy.core.network.generated.model.PartOfDay as PartOfDayDto

/** Result of one outbox pass. */
internal data class UploadReport(
    /** Rows the server accepted. */
    val uploaded: Int,
    /** Rows the server rejected permanently and that were dropped from the outbox. */
    val dropped: Int,
)

/** One kind of outbox rows (SPEC §7.1 "leaves the phone"); `SyncWorker` runs every uploader. */
internal interface OutboxUploader {
    /**
     * Uploads every pending row. A retryable failure (offline, `5xx`, session expired) stops the pass and is
     * returned; the rows stay PENDING and the next pass retries them.
     */
    suspend fun upload(): Result<UploadReport>
}

/** `POST /patient/tasks/{taskId}/completions` — id, date and the optional note (idempotent by id on the server). */
internal class TaskCompletionUploader
    @Inject
    constructor(
        private val tasksApi: TasksApi,
        private val completionDao: TaskCompletionDao,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : OutboxUploader {
        override suspend fun upload(): Result<UploadReport> =
            withContext(ioDispatcher) {
                appResultOf {
                    var uploaded = 0
                    var dropped = 0
                    for (completion in completionDao.pending()) {
                        val request = completion.toRequestOrNull()
                        val error = request?.let { appResultOf { send(it) }.exceptionOrNull() }
                        when {
                            // Ids that are not UUIDs can never be sent.
                            request == null -> dropped++

                            error == null -> uploaded++

                            error.isPermanentUploadFailure() -> dropped++

                            else -> throw error
                        }
                        completionDao.markSynced(listOf(completion.id))
                    }
                    UploadReport(uploaded, dropped)
                }
            }

        private suspend fun send(request: Pair<UUID, TaskCompletion>) {
            tasksApi.postTaskCompletion(request.first, request.second).requireSuccess()
        }
    }

/** `taskId` and the request body, or `null` when an id is not a UUID. */
private fun TaskCompletionEntity.toRequestOrNull(): Pair<UUID, TaskCompletion>? {
    val completionId = uuidOrNull(id)
    val task = uuidOrNull(taskId)
    return if (completionId == null || task == null) {
        null
    } else {
        task to TaskCompletion(completionDate = date, id = completionId, note = note)
    }
}

internal fun uuidOrNull(value: String): UUID? =
    try {
        UUID.fromString(value)
    } catch (_: IllegalArgumentException) {
        null
    }

/**
 * `PUT /patient/moment-stats/{weekStart}` — the only moment data that leaves the phone: date × part of day × source ×
 * count, no timestamps, no descriptions. Uploaded only with the "Liczniki momentów na serwerze" consent; without it
 * the buckets stay PENDING on the phone.
 */
internal class MomentStatsUploader
    @Inject
    constructor(
        private val momentsApi: MomentsApi,
        private val bucketDao: MomentBucketDao,
        private val settingsStore: SettingsStore,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : OutboxUploader {
        override suspend fun upload(): Result<UploadReport> =
            withContext(ioDispatcher) {
                appResultOf {
                    if (!settingsStore.settings
                            .first()
                            .consents.momentCounters
                    ) {
                        return@appResultOf UploadReport(0, 0)
                    }
                    var uploaded = 0
                    var dropped = 0
                    val weeks =
                        bucketDao
                            .pending()
                            .map { weekStart(it.date) }
                            .distinct()
                            .sorted()
                    for (week in weeks) {
                        // PUT replaces the whole week, so every bucket of the week is sent, not only the changed ones.
                        val buckets = bucketDao.between(week, week.plusDays(DAYS_IN_WEEK - 1))
                        val error = appResultOf { send(week, buckets) }.exceptionOrNull()
                        when {
                            error == null -> uploaded += buckets.size
                            error.isPermanentUploadFailure() -> dropped += buckets.size
                            else -> throw error
                        }
                        buckets.forEach { bucketDao.markSynced(it.date, it.partOfDay, it.source, it.count) }
                    }
                    UploadReport(uploaded, dropped)
                }
            }

        private suspend fun send(
            week: LocalDate,
            buckets: List<MomentBucketEntity>,
        ) {
            momentsApi.putMomentStats(week, MomentStatsRequest(buckets.toDtos())).requireSuccess()
        }

        private companion object {
            const val DAYS_IN_WEEK = 7L
        }
    }

/**
 * Wire buckets of one week. The backend has four parts of day (no MIDDAY, D-096): MIDDAY counts go to AFTERNOON and
 * buckets that land on the same date, part of day and source are summed.
 */
internal fun List<MomentBucketEntity>.toDtos(): List<MomentBucketDto> =
    groupBy { bucket -> Triple(bucket.date, wirePartOf(bucket.partOfDay), wireSourceOf(bucket.source)) }
        .map { (key, group) ->
            MomentBucketDto(
                date = key.first,
                partOfDay = key.second,
                source = key.third,
                count = group.sumOf { it.count },
            )
        }

private fun wirePartOf(partOfDay: PartOfDay): PartOfDayDto =
    when (partOfDay) {
        PartOfDay.NIGHT -> PartOfDayDto.NIGHT
        PartOfDay.MORNING -> PartOfDayDto.MORNING
        PartOfDay.MIDDAY -> PartOfDayDto.AFTERNOON
        PartOfDay.AFTERNOON -> PartOfDayDto.AFTERNOON
        PartOfDay.EVENING -> PartOfDayDto.EVENING
    }

private fun wireSourceOf(source: MomentSource): MomentSourceDto =
    when (source) {
        MomentSource.WATCH -> MomentSourceDto.WATCH
        MomentSource.MANUAL -> MomentSourceDto.MANUAL
    }
