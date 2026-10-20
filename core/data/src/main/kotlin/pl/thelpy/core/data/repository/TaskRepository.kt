package pl.thelpy.core.data.repository

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.common.appResultOf
import pl.thelpy.core.data.mapper.toEntityOrNull
import pl.thelpy.core.data.mapper.toModel
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.database.dao.TaskCompletionDao
import pl.thelpy.core.database.dao.TaskDao
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.network.error.bodyOrThrow
import pl.thelpy.core.network.generated.api.TasksApi
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/**
 * Homework (`GET /patient/tasks`) cached in Room, completions recorded on the phone and uploaded through the outbox
 * (`POST /patient/tasks/{taskId}/completions`: id, date and the optional note only).
 */
public interface TaskRepository {
    /** Active tasks. */
    public val tasks: Flow<List<HomeworkTask>>

    public fun observeTask(id: String): Flow<HomeworkTask?>

    /** Completions with `from <= date <= to`. */
    public fun observeCompletions(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<TaskCompletion>>

    /** Completions of one task, newest first. */
    public fun observeCompletionsForTask(taskId: String): Flow<List<TaskCompletion>>

    /** Replaces the cached tasks with the server's list. Failures leave the cache untouched. */
    public suspend fun refresh(): Result<Unit>

    /** Records a completion locally (pending upload) and schedules the upload. */
    public suspend fun complete(
        taskId: String,
        date: LocalDate,
        note: String? = null,
    ): TaskCompletion
}

internal class OfflineFirstTaskRepository
    @Inject
    constructor(
        private val tasksApi: TasksApi,
        private val taskDao: TaskDao,
        private val completionDao: TaskCompletionDao,
        private val syncRequester: SyncRequester,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : TaskRepository {
        override val tasks: Flow<List<HomeworkTask>> =
            taskDao.observeActive().map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override fun observeTask(id: String): Flow<HomeworkTask?> =
            taskDao.observe(id).map { it?.toModel() }.distinctUntilChanged()

        override fun observeCompletions(
            from: LocalDate,
            to: LocalDate,
        ): Flow<List<TaskCompletion>> =
            completionDao.observeBetween(from, to).map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override fun observeCompletionsForTask(taskId: String): Flow<List<TaskCompletion>> =
            completionDao.observeForTask(taskId).map { list -> list.map { it.toModel() } }.distinctUntilChanged()

        override suspend fun refresh(): Result<Unit> =
            withContext(ioDispatcher) {
                appResultOf {
                    val tasks = tasksApi.getPatientTasks().bodyOrThrow().tasks
                    taskDao.replaceAll(tasks.mapNotNull { it.toEntityOrNull() })
                }
            }

        override suspend fun complete(
            taskId: String,
            date: LocalDate,
            note: String?,
        ): TaskCompletion {
            val entity =
                TaskCompletionEntity(
                    id = UUID.randomUUID().toString(),
                    taskId = taskId,
                    date = date,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                    syncState = SyncState.PENDING,
                )
            completionDao.insert(entity)
            syncRequester.requestSync()
            return entity.toModel()
        }
    }
