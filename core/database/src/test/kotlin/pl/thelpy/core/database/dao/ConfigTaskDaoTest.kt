package pl.thelpy.core.database.dao

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.database.DatabaseTest
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.database.model.TaskEntity
import pl.thelpy.core.model.TaskKind
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class ConfigTaskDaoTest : DatabaseTest() {
    private val breathing =
        TaskEntity(
            id = "task-breathing",
            title = "Ćwiczenie oddechowe",
            description = "5 minut rano",
            kind = TaskKind.RECURRING,
            daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            dueDate = null,
            reminderTime = LocalTime.of(8, 30),
            active = true,
        )
    private val letter =
        TaskEntity(
            id = "task-letter",
            title = "List do siebie",
            description = "Przed sesją",
            kind = TaskKind.ONCE,
            daysOfWeek = emptySet(),
            dueDate = LocalDate.of(2026, 3, 4),
            reminderTime = null,
            active = false,
        )

    @Test
    fun configCacheKeepsOneRow() =
        runTest {
            val dao = db.configCacheDao()
            dao.observe().test {
                assertNull(awaitItem())
                dao.upsert(ConfigCacheEntity(version = 1, json = """{"version":1}""", fetchedAt = T0))
                assertEquals(1, awaitItem()?.version)
                dao.upsert(ConfigCacheEntity(version = 2, json = """{"version":2}""", fetchedAt = t0Plus(60)))
                assertEquals(ConfigCacheEntity(1, 2, """{"version":2}""", t0Plus(60)), awaitItem())
                dao.clear()
                assertNull(awaitItem())
            }
        }

    @Test
    fun tasksRoundTripAndReplaceAll() =
        runTest {
            val dao = db.taskDao()
            dao.replaceAll(listOf(breathing, letter))

            assertEquals(listOf(letter, breathing), dao.observeAll().first())
            assertEquals(listOf(breathing), dao.observeActive().first())
            assertEquals(letter, dao.observe("task-letter").first())

            val renamed = breathing.copy(title = "Oddech", daysOfWeek = setOf(DayOfWeek.SUNDAY))
            dao.replaceAll(listOf(renamed))

            assertEquals(listOf(renamed), dao.getAll())
            assertNull(dao.observe("task-letter").first())
        }

    @Test
    fun completionsSurviveTaskRefresh() =
        runTest {
            db.taskDao().replaceAll(listOf(breathing))
            val completion = TaskCompletionEntity("c-1", breathing.id, LocalDate.of(2026, 3, 2), "Pomogło")
            db.taskCompletionDao().insert(completion)

            db.taskDao().replaceAll(emptyList())

            assertEquals(listOf(completion), db.taskCompletionDao().observeForTask(breathing.id).first())
        }

    @Test
    fun outboxReturnsPendingCompletionsOnly() =
        runTest {
            val dao = db.taskCompletionDao()
            val first = TaskCompletionEntity("c-1", breathing.id, LocalDate.of(2026, 3, 2), null)
            val second = TaskCompletionEntity("c-2", breathing.id, LocalDate.of(2026, 3, 4), "ok")
            val synced = TaskCompletionEntity("c-0", letter.id, LocalDate.of(2026, 3, 1), null, SyncState.SYNCED)
            dao.insert(second)
            dao.insert(first)
            dao.insert(synced)

            assertEquals(listOf(first, second), dao.pending())

            assertEquals(1, dao.markSynced(listOf("c-1")))
            assertEquals(listOf(second), dao.pending())
            assertEquals(
                SyncState.SYNCED,
                dao
                    .observeForTask(breathing.id)
                    .first()
                    .single { it.id == "c-1" }
                    .syncState,
            )
        }

    @Test
    fun completionsBetweenDatesAndDelete() =
        runTest {
            val dao = db.taskCompletionDao()
            listOf(1, 2, 8).forEach { day ->
                dao.insert(TaskCompletionEntity("c-$day", breathing.id, LocalDate.of(2026, 3, day), null))
            }

            val week = dao.observeBetween(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 8)).first()
            assertEquals(listOf("c-2", "c-8"), week.map { it.id })

            assertEquals(1, dao.delete("c-2"))
            assertEquals(listOf("c-1", "c-8"), dao.pending().map { it.id })
        }
}
