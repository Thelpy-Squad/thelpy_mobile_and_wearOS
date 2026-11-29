package pl.thelpy.wear.outbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Duration
import java.util.UUID

/** Arousal test: the raw file queue (store, ack, retention, clear) with its files. */
@RunWith(AndroidJUnit4::class)
internal class RawOutboxTest {
    @get:Rule
    val db = OutboxTestRule()

    private val clock get() = db.clock
    private val raw get() = db.rawOutbox

    @Test
    fun aStoredFileWaitsAndPendingListsTheOldestMinuteFirst() =
        runTest {
            val t = clock.instant()
            val later = rawFileIn(db.rawFolder, uuid(2), t.plusSeconds(60))
            val earlier = rawFileIn(db.rawFolder, uuid(1), t)
            assertTrue(raw.store { later })
            assertTrue(raw.store { earlier })

            val pending = raw.pending()

            assertEquals(listOf("${uuid(1)}", "${uuid(2)}"), pending.map { it.fileId })
            assertEquals(earlier.file.absolutePath, pending.first().path)
            assertEquals(16L, pending.first().bytes)
            assertEquals(t, raw.oldestWindowStart())
            assertTrue(earlier.file.isFile)
        }

    @Test
    fun aFileClosedBeforeAClearIsDeletedAndNotStored() =
        runTest {
            val closed = rawFileIn(db.rawFolder, uuid(3), clock.instant())

            val stored =
                raw.store {
                    raw.clear()
                    closed
                }

            assertFalse(stored)
            assertFalse(closed.file.exists())
            assertEquals(emptyList<String>(), raw.pending().map { it.fileId })
        }

    @Test
    fun anAckDeletesItsRowAndFileOnceOnly() =
        runTest {
            val stored = rawFileIn(db.rawFolder, uuid(4), clock.instant())
            raw.store { stored }

            assertTrue(raw.acknowledge(uuid(4)))
            assertFalse(raw.acknowledge(uuid(4)))
            assertFalse(raw.acknowledge(uuid(99)))

            assertFalse(stored.file.exists())
            assertEquals(emptyList<String>(), raw.pending().map { it.fileId })
        }

    @Test
    fun filesOlderThanTheRetentionAreDeletedAndCountedAsDropped() =
        runTest {
            val old = rawFileIn(db.rawFolder, uuid(5), clock.instant())
            raw.store { old }
            clock.advanceBy(Duration.ofHours(25))
            val fresh = rawFileIn(db.rawFolder, uuid(6), clock.instant())
            raw.store { fresh }

            assertEquals(listOf("${uuid(6)}"), raw.pending().map { it.fileId })
            assertFalse(old.file.exists())
            assertTrue(fresh.file.exists())
            assertEquals(1L, db.dao.counter(OutboxDao.DROPPED_RAW_FILES))
        }

    @Test
    fun clearDeletesEveryRowAndFinishedFileButKeepsAnOpenPartFile() =
        runTest {
            val stored = rawFileIn(db.rawFolder, uuid(7), clock.instant())
            raw.store { stored }
            val orphan = File(db.rawFolder, "${uuid(8)}.csv.gz").apply { writeText("orphan") }
            val open = File(db.rawFolder, "${uuid(9)}.csv.gz.part").apply { writeText("open") }

            raw.clear()

            assertEquals(emptyList<String>(), raw.pending().map { it.fileId })
            assertFalse(stored.file.exists())
            assertFalse(orphan.exists())
            assertTrue(open.exists())
            assertEquals(null, db.dao.counter(OutboxDao.DROPPED_RAW_FILES))
        }

    @Test
    fun aRowWhoseFileIsGoneIsDroppedInsteadOfBlockingTheQueue() =
        runTest {
            val gone = rawFileIn(db.rawFolder, uuid(10), clock.instant())
            val kept = rawFileIn(db.rawFolder, uuid(11), clock.instant().plusSeconds(60))
            raw.store { gone }
            raw.store { kept }
            gone.file.delete()

            assertEquals(listOf("${uuid(11)}"), raw.pending().map { it.fileId })
        }

    @Test
    fun recordAttemptCountsTheSendsAndTheirTime() =
        runTest {
            val stored = rawFileIn(db.rawFolder, uuid(12), clock.instant())
            raw.store { stored }

            raw.recordAttempt("${uuid(12)}")
            clock.advanceBy(Duration.ofMinutes(5))
            raw.recordAttempt("${uuid(12)}")

            val row = raw.pending().single()
            assertEquals(2, row.attempts)
            assertEquals(clock.instant(), row.lastAttemptAt)
        }

    @Test
    fun pruneDeletesOrphanFilesOlderThanTheRetentionAndKeepsIndexedAndOpenOnes() =
        runTest {
            val indexed = rawFileIn(db.rawFolder, uuid(13), clock.instant())
            raw.store { indexed }
            val oldOrphan = File(db.rawFolder, "${uuid(14)}.csv.gz").apply { writeText("orphan") }
            val youngOrphan = File(db.rawFolder, "${uuid(15)}.csv.gz").apply { writeText("orphan") }
            val open = File(db.rawFolder, "${uuid(16)}.csv.gz.part").apply { writeText("open") }
            val now = clock.millis()
            indexed.file.setLastModified(now - Duration.ofHours(25).toMillis())
            oldOrphan.setLastModified(now - Duration.ofHours(25).toMillis())
            youngOrphan.setLastModified(now - Duration.ofHours(23).toMillis())
            open.setLastModified(now - Duration.ofHours(25).toMillis())

            raw.prune()

            assertFalse(oldOrphan.exists())
            assertTrue(youngOrphan.exists())
            assertTrue(open.exists())
            assertTrue(indexed.file.exists())
            assertEquals(listOf("${uuid(13)}"), raw.pending().map { it.fileId })
            assertEquals(null, db.dao.counter(OutboxDao.DROPPED_RAW_FILES))
        }

    @Test
    fun aMinuteClosedLateIsKeptWhenItIsStoredEvenIfItsLastWriteIsOlderThanTheRetention() =
        runTest {
            val closed = rawFileIn(db.rawFolder, uuid(17), clock.instant())
            closed.file.setLastModified(clock.millis() - Duration.ofHours(25).toMillis())

            assertTrue(raw.store { closed })

            assertTrue(closed.file.exists())
            assertEquals(listOf("${uuid(17)}"), raw.pending().map { it.fileId })
        }

    private fun uuid(n: Long): UUID = UUID(0, n)
}
