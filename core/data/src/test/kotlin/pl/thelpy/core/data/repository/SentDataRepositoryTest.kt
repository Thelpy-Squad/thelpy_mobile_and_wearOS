package pl.thelpy.core.data.repository

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.database.model.MomentBucketEntity
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.ShareMode
import pl.thelpy.core.database.model.SyncState
import pl.thelpy.core.database.model.TaskCompletionEntity
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.PartOfDay
import java.time.Instant
import java.time.LocalDate

/** P30 history: only what the outbox marked as sent, counted (T-073). */
class SentDataRepositoryTest : DataTest() {
    private val repository by lazy { OutboxSentDataRepository(db) }
    private val day = LocalDate.of(2026, 3, 2)

    @Test
    fun nothingIsSentOnAFreshPhone() =
        runTest {
            repository.summary.test {
                val summary = awaitItem()
                assertEquals(SentDataSummary(), summary)
                assertTrue(summary.isEmpty)
            }
        }

    @Test
    fun countsOnlySyncedCompletionsCounterDaysAndSharedNotes() =
        runTest {
            val completions = db.taskCompletionDao()
            completions.insert(TaskCompletionEntity("c1", "t1", day, note = null, syncState = SyncState.SYNCED))
            completions.insert(TaskCompletionEntity("c2", "t1", day.plusDays(1), note = null, SyncState.SYNCED))
            completions.insert(TaskCompletionEntity("c3", "t2", day, note = null, syncState = SyncState.PENDING))
            val buckets = db.momentBucketDao()
            buckets.upsert(MomentBucketEntity(day, PartOfDay.MORNING, MomentSource.WATCH, 2, SyncState.SYNCED))
            buckets.upsert(MomentBucketEntity(day, PartOfDay.EVENING, MomentSource.MANUAL, 1, SyncState.SYNCED))
            buckets.upsert(
                MomentBucketEntity(day.plusDays(1), PartOfDay.MIDDAY, MomentSource.WATCH, 1, SyncState.PENDING),
            )
            val cycles = db.noteCycleDao()
            val start = Instant.parse("2026-02-26T16:00:00Z")
            cycles.insert(NoteCycleEntity("old", "s0", start, archivedAt = start, ShareMode.SHARED, sharedAt = start))
            cycles.insert(NoteCycleEntity("kept", "s1", start, archivedAt = start, ShareMode.PRIVATE))
            cycles.insert(NoteCycleEntity("active", "s2", start))

            repository.summary.test {
                assertEquals(
                    SentDataSummary(taskCompletions = 2, momentCounterDays = 1, sharedNotes = 1),
                    awaitItem(),
                )
            }
        }
}
