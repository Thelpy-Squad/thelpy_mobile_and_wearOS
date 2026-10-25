package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.partOfDay
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.RawSensorSamples
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.testing.fakes.CallRecorder
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

public class FakeRatingRepository(
    initial: List<Rating> = emptyList(),
) : RatingRepository {
    public val ratingsFlow: MutableStateFlow<Map<LocalDate, Rating>> = MutableStateFlow(initial.associateBy { it.date })

    override fun observeRating(date: LocalDate): Flow<Rating?> = ratingsFlow.map { it[date] }

    override fun observeRatings(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<Rating>> = ratingsFlow.map { all -> all.values.filter { it.date in from..to }.sortedBy { it.date } }

    override suspend fun save(rating: Rating) {
        ratingsFlow.update { it + (rating.date to rating) }
    }

    override suspend fun delete(date: LocalDate) {
        ratingsFlow.update { it - date }
    }
}

/** In-memory [TaskRepository]; [refresh] publishes [remoteTasks] or fails with [refreshFailure]. */
public class FakeTaskRepository(
    initial: List<HomeworkTask> = emptyList(),
) : TaskRepository {
    public val tasksFlow: MutableStateFlow<List<HomeworkTask>> = MutableStateFlow(initial)
    public val completionsFlow: MutableStateFlow<List<TaskCompletion>> = MutableStateFlow(emptyList())
    public var remoteTasks: List<HomeworkTask>? = null
    public var refreshFailure: AppError? = null

    override val tasks: Flow<List<HomeworkTask>> = tasksFlow.map { list -> list.filter { it.active } }

    override fun observeTask(id: String): Flow<HomeworkTask?> =
        tasksFlow.map { list -> list.firstOrNull { it.id == id } }

    override fun observeCompletions(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<TaskCompletion>> = completionsFlow.map { list -> list.filter { it.date in from..to } }

    override fun observeCompletionsForTask(taskId: String): Flow<List<TaskCompletion>> =
        completionsFlow.map { list -> list.filter { it.taskId == taskId }.sortedByDescending { it.date } }

    override suspend fun refresh(): Result<Unit> {
        refreshFailure?.let { return Result.failure(it) }
        remoteTasks?.let { tasksFlow.value = it }
        return Result.success(Unit)
    }

    override suspend fun complete(
        taskId: String,
        date: LocalDate,
        note: String?,
    ): TaskCompletion {
        val completion = TaskCompletion(UUID.randomUUID().toString(), taskId, date, note)
        completionsFlow.update { it + completion }
        return completion
    }
}

/** In-memory [MomentRepository] keeping bucket counts like the real one. */
public class FakeMomentRepository(
    private val clock: Clock,
    initial: List<Moment> = emptyList(),
) : MomentRepository {
    public val momentsFlow: MutableStateFlow<List<Moment>> = MutableStateFlow(initial)
    public val bucketsFlow: MutableStateFlow<Map<Triple<LocalDate, PartOfDay, MomentSource>, Int>> =
        MutableStateFlow(
            initial.groupingBy { Triple(it.startedAt.warsawDate(), it.startedAt.partOfDay(), it.source) }.eachCount(),
        )

    override val moments: Flow<List<Moment>> = momentsFlow.map { list -> list.sortedByDescending { it.startedAt } }

    override fun observeMoments(status: MomentStatus): Flow<List<Moment>> =
        moments.map { list -> list.filter { it.status == status } }

    override fun observeMoment(id: String): Flow<Moment?> = momentsFlow.map { list -> list.firstOrNull { it.id == id } }

    override fun observeBuckets(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<MomentBucket>> =
        bucketsFlow.map { buckets ->
            buckets
                .filterKeys { it.first in from..to }
                .map { (key, count) -> MomentBucket(key.first, key.second, key.third, count) }
                .sortedWith(compareBy({ it.date }, { it.partOfDay }, { it.source }))
        }

    override suspend fun record(
        source: MomentSource,
        startedAt: Instant,
        detectorVersion: String?,
        id: String,
    ): Moment {
        momentsFlow.value.firstOrNull { it.id == id }?.let { return it }
        val moment = Moment(id, startedAt, source, MomentStatus.TO_DESCRIBE, null, emptySet(), false, detectorVersion)
        momentsFlow.update { it + moment }
        changeBucket(moment, +1)
        return moment
    }

    override suspend fun markNow(): Moment = record(MomentSource.MANUAL, clock.instant())

    override suspend fun describe(
        id: String,
        description: String?,
        feelings: Set<String>,
        takeToSession: Boolean,
    ) {
        momentsFlow.update { list ->
            list.map {
                if (it.id != id) {
                    it
                } else {
                    it.copy(
                        status = MomentStatus.DESCRIBED,
                        description = description,
                        feelings = feelings,
                        takeToSession = takeToSession,
                    )
                }
            }
        }
    }

    override suspend fun delete(id: String) {
        val moment = momentsFlow.value.firstOrNull { it.id == id } ?: return
        momentsFlow.update { list -> list.filterNot { it.id == id } }
        changeBucket(moment, -1)
    }

    private fun changeBucket(
        moment: Moment,
        delta: Int,
    ) {
        val key = Triple(moment.startedAt.warsawDate(), moment.startedAt.partOfDay(), moment.source)
        bucketsFlow.update { it + (key to ((it[key] ?: 0) + delta).coerceAtLeast(0)) }
    }
}

public class FakeSensorRepository : SensorRepository {
    public val windowsFlow: MutableStateFlow<List<SensorWindow>> = MutableStateFlow(emptyList())
    public val baselineFlow: MutableStateFlow<Baseline?> = MutableStateFlow(null)
    public val retentionCalls: CallRecorder<Instant> = CallRecorder()
    public var rawSamples: RawSensorSamples = RawSensorSamples(emptyList(), emptyList(), emptyList())

    override fun observeWindows(
        from: Instant,
        to: Instant,
    ): Flow<List<SensorWindow>> = windowsFlow.map { list -> list.between(from, to) }

    override suspend fun windowsBetween(
        from: Instant,
        to: Instant,
    ): List<SensorWindow> = windowsFlow.value.between(from, to)

    override val latestBaseline: Flow<Baseline?> = baselineFlow

    override suspend fun saveBaseline(baseline: Baseline) {
        baselineFlow.value = baseline
    }

    override suspend fun deleteRawDataBefore(cutoff: Instant): Int {
        retentionCalls.record(cutoff)
        return 0
    }

    override suspend fun rawSamplesBetween(
        from: Instant,
        to: Instant,
    ): RawSensorSamples {
        fun Instant.inRange() = !isBefore(from) && isBefore(to)
        return RawSensorSamples(
            ibi = rawSamples.ibi.filter { it.ts.inRange() },
            eda = rawSamples.eda.filter { it.ts.inRange() },
            motion = rawSamples.motion.filter { it.ts.inRange() },
        )
    }

    private fun List<SensorWindow>.between(
        from: Instant,
        to: Instant,
    ): List<SensorWindow> =
        filter { !it.windowStart.isBefore(from) && it.windowStart.isBefore(to) }.sortedBy { it.windowStart }
}
