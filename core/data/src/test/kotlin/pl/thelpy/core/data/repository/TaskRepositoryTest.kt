package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.Fixtures
import pl.thelpy.core.data.json
import pl.thelpy.core.data.problem
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.data.sync.TaskCompletionUploader
import pl.thelpy.core.data.sync.UploadReport
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.model.TaskKind
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicInteger

class TaskRepositoryTest : DataTest() {
    private val syncRequests = AtomicInteger()
    private val repository by lazy {
        OfflineFirstTaskRepository(
            api(),
            db.taskDao(),
            db.taskCompletionDao(),
            SyncRequester {
                syncRequests.incrementAndGet()
            },
            io,
        )
    }
    private val uploader by lazy { TaskCompletionUploader(api(), db.taskCompletionDao(), io) }
    private val monday = LocalDate.of(2026, 3, 2)

    @Test
    fun refreshReplacesTasksAndDropsUnknownKinds() =
        runTest {
            respond = { json(200, Fixtures.TASKS) }

            repository.refresh().getOrThrow()

            val all = db.taskDao().getAll()
            // WEEKLY_V2 cannot be scheduled by this client and is dropped.
            assertEquals(3, all.size)
            val active = repository.tasks.first()
            assertEquals(listOf("Oddech 4-7-8", "Zapisz jedną sytuację"), active.map { it.title })
            val breathing = active.first()
            assertEquals(TaskKind.RECURRING, breathing.kind)
            assertEquals(DayOfWeek.entries.toSet(), breathing.daysOfWeek)
            assertEquals(LocalTime.of(21, 0), breathing.reminderTime)
            assertEquals(LocalDate.of(2026, 3, 5), active[1].dueDate)
            // Unknown day and malformed reminder are ignored instead of failing the refresh.
            val walk = all.single { it.title == "Spacer bez telefonu" }
            assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), walk.daysOfWeek)
            assertEquals(null, walk.reminderTime)
        }

    @Test
    fun refreshFailureKeepsCachedTasks() =
        runTest {
            respond = { json(200, Fixtures.TASKS) }
            repository.refresh().getOrThrow()

            respond = { problem(500, "INTERNAL_ERROR") }
            assertTrue(repository.refresh().exceptionOrNull() is AppError.Server)

            assertEquals(2, repository.tasks.first().size)
        }

    @Test
    fun completionIsStoredPendingAndRequestsSync() =
        runTest {
            val completion = repository.complete(Fixtures.TASK_BREATHING_ID, monday, note = "  Poszło dobrze ")

            assertEquals("Poszło dobrze", completion.note)
            assertEquals(1, syncRequests.get())
            assertEquals(listOf(completion), repository.observeCompletionsForTask(Fixtures.TASK_BREATHING_ID).first())
            assertEquals(listOf(completion), repository.observeCompletions(monday, monday).first())
            assertEquals(
                SyncState.PENDING,
                db
                    .taskCompletionDao()
                    .pending()
                    .single()
                    .syncState,
            )
        }

    @Test
    fun uploadMarksRowsSyncedOn2xxAndSendsOnlyIdDateAndNote() =
        runTest {
            respond = { json(201) }
            val completion = repository.complete(Fixtures.TASK_BREATHING_ID, monday, note = "ok")

            assertEquals(UploadReport(uploaded = 1, dropped = 0), uploader.upload().getOrThrow())

            val request = requests.single()
            assertEquals("POST", request.method)
            assertEquals("/patient/tasks/${Fixtures.TASK_BREATHING_ID}/completions", request.path)
            val body = Json.parseToJsonElement(request.bodyText).jsonObject
            assertEquals(setOf("completionDate", "id", "note"), body.keys)
            assertEquals(completion.id, body.getValue("id").jsonPrimitive.content)
            assertEquals("2026-03-02", body.getValue("completionDate").jsonPrimitive.content)
            assertEquals(emptyList<Any>(), db.taskCompletionDao().pending())
        }

    @Test
    fun uploadFailureKeepsRowsPending() =
        runTest {
            respond = { problem(503, "UNAVAILABLE") }
            repository.complete(Fixtures.TASK_BREATHING_ID, monday)
            repository.complete(Fixtures.TASK_NO_ID, monday)

            assertTrue(uploader.upload().exceptionOrNull() is AppError.Server)

            // The pass stops at the first retryable failure.
            assertEquals(1, requests.size)
            assertEquals(2, db.taskCompletionDao().pending().size)

            respond = { json(200) }
            assertEquals(UploadReport(uploaded = 2, dropped = 0), uploader.upload().getOrThrow())
            assertEquals(0, db.taskCompletionDao().pending().size)
        }

    @Test
    fun deletedTaskIsDroppedFromTheOutbox() =
        runTest {
            respond = { problem(404, "TASK_NOT_FOUND") }
            repository.complete(Fixtures.TASK_BREATHING_ID, monday)
            repository.complete("not-a-uuid", monday)

            assertEquals(UploadReport(uploaded = 0, dropped = 2), uploader.upload().getOrThrow())

            assertEquals(1, requests.size)
            assertEquals(0, db.taskCompletionDao().pending().size)
        }

    @Test
    fun noteIsOmittedWhenBlank() =
        runTest {
            respond = { json(201) }
            repository.complete(Fixtures.TASK_BREATHING_ID, monday, note = "   ")

            uploader.upload().getOrThrow()

            val body = Json.parseToJsonElement(requests.single().bodyText) as JsonObject
            assertEquals(setOf("completionDate", "id"), body.keys)
        }
}
