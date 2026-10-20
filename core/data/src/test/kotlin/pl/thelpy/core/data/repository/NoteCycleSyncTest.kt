package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.sync.RemoteSharedNoteSender
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.LocalDateTime

/** The notes cycle follows the session calendar (D-016) on the real Room repository. */
class NoteCycleSyncTest : DataTest() {
    private val notes by lazy {
        LocalNotesRepository(db, db.noteCycleDao(), db.noteContentDao(), RemoteSharedNoteSender(api(), io), clock)
    }
    private val config = FakeConfigRepository(TestData.config)
    private val sync by lazy { NoteCycleSync(config, notes, SessionCalendar(clock)) }

    @Test
    fun firstOpen_createsOneActiveCycle_forTheNextSession() =
        runTest {
            val cycle = sync.syncNow()

            assertEquals(TestData.nextSession.id, cycle.sessionId)
            assertEquals(cycle, sync.syncNow())
            assertEquals(
                cycle.id,
                notes.activeNote
                    .first()
                    ?.cycle
                    ?.id,
            )
        }

    @Test
    fun afterTheSessionStarts_theCycleIsArchivedWithItsContent_andANewOneStarts() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 16, 30))
            val before = sync.syncNow()
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            assertEquals(before, sync.syncNow())

            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 0))
            val after = sync.syncNow()

            assertNotEquals(before.id, after.id)
            assertNull(after.sessionId) // no session after 2026-03-05 in the persona config
            val archived = notes.archivedCycles.first().single()
            assertEquals(before.id, archived.id)
            assertEquals(TestData.nextSession.id, archived.sessionId)
            assertEquals(
                listOf("Dużo pracy"),
                notes
                    .observeNote(before.id)
                    .first()
                    ?.sections
                    ?.map { it.text },
            )
            assertTrue(
                notes.activeNote
                    .first()
                    ?.sections
                    .orEmpty()
                    .isEmpty(),
            )
            // A later open in the same cycle changes nothing.
            clock.setTo(LocalDateTime.of(2026, 3, 6, 9, 0))
            assertEquals(after, sync.syncNow())
        }

    @Test
    fun aCycleStartedAfterTheLastSession_staysActive() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 2, 9, 0))
            val cycle = sync.syncNow()
            clock.setTo(LocalDateTime.of(2026, 3, 5, 16, 59))

            assertEquals(cycle, sync.syncNow())
            assertTrue(notes.archivedCycles.first().isEmpty())
        }

    @Test
    fun withoutConfig_theCycleHasNoSession() =
        runTest {
            config.configFlow.value = null

            assertNull(sync.syncNow().sessionId)
        }
}
