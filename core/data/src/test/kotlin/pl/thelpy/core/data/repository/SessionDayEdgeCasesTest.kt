package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.sync.RemoteSharedNoteSender
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * T-054 session-day edge cases of the notes cycle on the real Room repository: DST days, two sessions in one week (and
 * one day), a cancelled session, therapy ended mid-cycle. Times are Europe/Warsaw wall-clock times.
 */
class SessionDayEdgeCasesTest : DataTest() {
    private val notes by lazy {
        LocalNotesRepository(db, db.noteCycleDao(), db.noteContentDao(), RemoteSharedNoteSender(api(), io), clock)
    }
    private val config = FakeConfigRepository(TestData.config)
    private val sync by lazy { NoteCycleSync(config, notes, SessionCalendar(clock)) }

    // --- DST -----------------------------------------------------------------------------------------------------

    @Test
    fun springForward_theCycleIsArchivedAt17LocalTime_notAnHourEarlierOrLater() =
        runTest {
            // Sunday 2026-03-29: 02:00 CET → 03:00 CEST. 17:00 CEST = 15:00 UTC.
            val dstSession = session("dst-spring", 2026, 3, 29, 17, 0)
            useSessions(dstSession)
            clock.setTo(LocalDateTime.of(2026, 3, 29, 1, 30))
            val before = sync.syncNow()
            clock.setTo(LocalDateTime.of(2026, 3, 29, 3, 30)) // Across the gap: nothing changes.
            assertEquals(before, sync.syncNow())
            clock.setTo(Instant.parse("2026-03-29T14:59:00Z")) // 16:59 CEST
            assertEquals(before, sync.syncNow())

            clock.setTo(Instant.parse("2026-03-29T15:00:00Z")) // 17:00 CEST
            val after = sync.syncNow()

            assertNotEquals(before.id, after.id)
            val archived = notes.archivedCycles.first().single()
            assertEquals(dstSession.id, archived.sessionId)
            assertEquals(LocalDate.of(2026, 3, 29), checkNotNull(archived.archivedAt).warsawDate())
        }

    @Test
    fun fallBack_aSessionInTheRepeatedHour_archivesAtItsOwnInstant() =
        runTest {
            // Sunday 2026-10-25: 03:00 CEST → 02:00 CET; 02:30 happens twice. The session is the first 02:30 (CEST).
            val repeated = Session("dst-autumn", Instant.parse("2026-10-25T00:30:00Z"), durationMinutes = 50)
            useSessions(repeated)
            clock.setTo(Instant.parse("2026-10-24T20:00:00Z"))
            val before = sync.syncNow()
            assertEquals(LocalDate.of(2026, 10, 25), repeated.startsAt.warsawDate())

            clock.setTo(Instant.parse("2026-10-25T00:29:59Z"))
            assertEquals(before, sync.syncNow())
            clock.setTo(Instant.parse("2026-10-25T00:30:00Z"))
            assertNotEquals(before.id, sync.syncNow().id)
            // The second 02:30 (CET) an hour later changes nothing more.
            clock.setTo(Instant.parse("2026-10-25T01:30:00Z"))
            assertEquals(1, notes.archivedCycles.first().size)
        }

    @Test
    fun weeklySessionAcrossDst_keeps17LocalTime_andOneCyclePerWeek() =
        runTest {
            val beforeDst = session("thu-1", 2026, 3, 26, 17, 0) // 16:00 UTC (CET)
            val afterDst = session("thu-2", 2026, 4, 2, 17, 0) // 15:00 UTC (CEST)
            useSessions(beforeDst, afterDst)
            assertEquals(Duration.ofDays(7).minusHours(1), Duration.between(beforeDst.startsAt, afterDst.startsAt))
            clock.setTo(LocalDateTime.of(2026, 3, 26, 17, 0))
            val cycle = sync.syncNow()
            assertEquals(afterDst.id, cycle.sessionId)

            clock.setTo(LocalDateTime.of(2026, 4, 2, 16, 59))
            assertEquals(cycle, sync.syncNow())
            clock.setTo(LocalDateTime.of(2026, 4, 2, 17, 0))
            assertNotEquals(cycle.id, sync.syncNow().id)
        }

    // --- Two sessions in one week / one day -----------------------------------------------------------------------

    @Test
    fun twoSessionsInOneWeek_eachEndsItsOwnCycle() =
        runTest {
            val monday = session("mon", 2026, 3, 2, 17, 0)
            val thursday = session("thu", 2026, 3, 5, 17, 0)
            useSessions(TestData.previousSession, monday, thursday)
            clock.setTo(LocalDateTime.of(2026, 3, 2, 9, 0))
            val first = sync.syncNow()
            assertEquals(monday.id, first.sessionId)
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Przed poniedziałkiem")

            clock.setTo(LocalDateTime.of(2026, 3, 2, 17, 0))
            val second = sync.syncNow()
            assertEquals(thursday.id, second.sessionId)
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Między sesjami")

            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 0))
            val third = sync.syncNow()

            assertNull(third.sessionId)
            assertEquals(listOf(second.id, first.id), notes.archivedCycles.first().map { it.id })
            assertEquals(listOf(monday.id, thursday.id), listOf(first, second).map { it.sessionId })
            assertEquals("Przed poniedziałkiem", text(first.id))
            assertEquals("Między sesjami", text(second.id))
        }

    @Test
    fun twoSessionsOnOneDay_theSecondGetsItsOwnCycle() =
        runTest {
            val morning = session("am", 2026, 3, 5, 10, 0)
            val afternoon = session("pm", 2026, 3, 5, 17, 0)
            useSessions(morning, afternoon)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 9, 0))
            assertEquals(morning.id, sync.syncNow().sessionId)

            clock.setTo(LocalDateTime.of(2026, 3, 5, 12, 0))
            val second = sync.syncNow()
            assertEquals(afternoon.id, second.sessionId)

            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 0))
            sync.syncNow()
            assertEquals(2, notes.archivedCycles.first().size)
        }

    // --- Cancelled session ----------------------------------------------------------------------------------------

    @Test
    fun cancelledSession_doesNotArchive_theCycleMovesToTheNextSession_andItsChoiceIsReset() =
        runTest {
            val cancelled = TestData.nextSession // Thursday 2026-03-05 17:00
            val next = session("next-week", 2026, 3, 12, 17, 0)
            useSessions(TestData.previousSession, cancelled, next)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 9, 0))
            val cycle = sync.syncNow()
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            notes.setShareMode(cycle.id, NoteShareMode.SHARED) // Shared on the morning of the session day.

            useSessions(TestData.previousSession, next) // The therapist cancels the session.
            clock.setTo(LocalDateTime.of(2026, 3, 5, 18, 0))
            val after = sync.syncNow()

            assertEquals(cycle.id, after.id)
            assertTrue(notes.archivedCycles.first().isEmpty())
            val stored = checkNotNull(notes.activeNote.first())
            assertEquals(next.id, stored.cycle.sessionId)
            assertEquals(NoteShareMode.NONE, stored.cycle.shareMode)
            assertNull(stored.cycle.sharedAt)
            assertEquals(after, stored.cycle)
            assertEquals("Dużo pracy", text(cycle.id))

            // The cycle now ends at the next session.
            clock.setTo(LocalDateTime.of(2026, 3, 12, 17, 0))
            assertNotEquals(cycle.id, sync.syncNow().id)
            assertEquals(
                next.id,
                notes.archivedCycles
                    .first()
                    .single()
                    .sessionId,
            )
        }

    @Test
    fun aMovedSessionWithTheSameId_keepsTheChoice() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 9, 0))
            val cycle = sync.syncNow()
            notes.setShareMode(cycle.id, NoteShareMode.AT_SESSION)
            val moved = TestData.nextSession.copy(startsAt = TestData.nextSession.startsAt.plus(Duration.ofDays(1)))

            useSessions(TestData.previousSession, moved)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 18, 0))

            assertEquals(NoteShareMode.AT_SESSION, sync.syncNow().shareMode)
        }

    // --- Therapy ended mid-cycle ----------------------------------------------------------------------------------

    @Test
    fun therapyEndedMidCycle_theCycleStaysActiveWithItsContent_andIsNeverArchived() =
        runTest {
            clock.setTo(LocalDateTime.of(2026, 3, 3, 9, 0))
            val cycle = sync.syncNow()
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")

            config.configFlow.value =
                TestData.config.copy(therapyStatus = TherapyStatus.ENDED, sessions = listOf(TestData.previousSession))
            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 30)) // When the cancelled session would have started.
            val after = sync.syncNow()

            assertEquals(cycle.id, after.id)
            assertNull(after.sessionId)
            assertTrue(notes.archivedCycles.first().isEmpty())
            assertEquals("Dużo pracy", text(cycle.id))
        }

    private fun useSessions(vararg sessions: Session) {
        config.configFlow.value = TestData.config.copy(sessions = sessions.toList())
    }

    private suspend fun text(cycleId: String): String? =
        notes
            .observeNote(cycleId)
            .first()
            ?.sections
            ?.single()
            ?.text

    private fun session(
        id: String,
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
    ): Session =
        Session(
            id,
            LocalDateTime.of(year, month, day, hour, minute).atZone(WARSAW_ZONE).toInstant(),
            durationMinutes = 50,
        )
}
