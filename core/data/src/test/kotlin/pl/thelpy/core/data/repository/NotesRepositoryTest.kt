package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.json
import pl.thelpy.core.data.problem
import pl.thelpy.core.data.sync.RemoteSharedNoteSender
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.NoteItemKind
import pl.thelpy.core.model.NoteShareMode
import java.time.Duration

class NotesRepositoryTest : DataTest() {
    private val repository by lazy {
        LocalNotesRepository(db, db.noteCycleDao(), db.noteContentDao(), RemoteSharedNoteSender(api(), io), clock)
    }
    private val sessionId = "9c4a1b2d-3e5f-4a6b-8c7d-e9f0a1b2c3d4"

    @Test
    fun activeCycleIsCreatedOnceAndHoldsSectionsAndItems() =
        runTest {
            assertNull(repository.activeNote.first())

            val cycle = repository.ensureActiveCycle(sessionId)
            assertEquals(cycle, repository.ensureActiveCycle(sessionId = "other"))

            repository.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            clock.advanceBy(Duration.ofMinutes(1))
            repository.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy, mało snu")
            val item = repository.addItem(momentId = null, feeling = Feelings.UNEASE, label = "niepokój")

            val note = checkNotNull(repository.activeNote.first())
            assertEquals(cycle.id, note.cycle.id)
            assertEquals(sessionId, note.cycle.sessionId)
            assertEquals(listOf("Dużo pracy, mało snu"), note.sections.map { it.text })
            assertEquals(clock.instant(), note.sections.single().updatedAt)
            assertEquals(listOf(item), note.items)
            assertEquals(NoteItemKind.FEELING, item.kind)
        }

    @Test
    fun itemsCanBeRemovedOneByOneOrPerMoment() =
        runTest {
            val first = repository.addItem(momentId = "moment-1", feeling = null, label = "Wt 09:12")
            repository.addItem(momentId = "moment-1", feeling = null, label = "Wt 09:12 (2)")
            val feeling = repository.addItem(momentId = null, feeling = Feelings.ANGER, label = "złość")

            repository.removeItem(first.id)
            repository.removeItemsForMoment("moment-1")

            assertEquals(listOf(feeling), repository.activeNote.first()?.items)
        }

    @Test
    fun newCycleArchivesTheActiveOne() =
        runTest {
            val old = repository.ensureActiveCycle(sessionId)
            repository.saveSection("talk", "O czym chcę porozmawiać", "Praca")
            clock.advanceBy(Duration.ofDays(3))

            val next = repository.startNewCycle(sessionId = "next-session")

            assertNotEquals(old.id, next.id)
            assertEquals(
                next.id,
                repository.activeNote
                    .first()
                    ?.cycle
                    ?.id,
            )
            val archived = repository.archivedCycles.first().single()
            assertEquals(old.id, archived.id)
            assertEquals(clock.instant(), archived.archivedAt)
            // The archived note keeps its content (read-only in P26).
            assertEquals(
                listOf("Praca"),
                repository
                    .observeNote(old.id)
                    .first()
                    ?.sections
                    ?.map { it.text },
            )
        }

    @Test
    fun shareSendsOnlyWrittenSectionsAndItemLabels() =
        runTest {
            respond = { json(204) }
            val cycle = repository.ensureActiveCycle(sessionId)
            repository.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            repository.saveSection("talk", "O czym chcę porozmawiać", "   ")
            repository.addItem(momentId = "moment-1", feeling = null, label = "Rozmowa z szefem")
            clock.advanceBy(Duration.ofSeconds(1))
            repository.addItem(momentId = null, feeling = Feelings.UNEASE, label = "niepokój")

            val payload = repository.buildSharePayload(cycle.id)
            assertEquals(listOf("week"), payload.sections.map { it.key })

            repository.share(cycle.id, sessionId).getOrThrow()

            val request = requests.single()
            assertEquals("PUT", request.method)
            assertEquals("/api/v1/patient/sessions/$sessionId/shared-note", request.path)
            assertEquals(
                """{"cycleId":"${cycle.id}","sections":[{"key":"week","title":"Co się wydarzyło w tym tygodniu",""" +
                    """"text":"Dużo pracy"}],"items":[{"kind":"MOMENT","label":"Rozmowa z szefem"},""" +
                    """{"kind":"FEELING","label":"niepokój"}]}""",
                request.bodyText,
            )
            val shared = checkNotNull(repository.activeNote.first()).cycle
            assertEquals(NoteShareMode.SHARED, shared.shareMode)
            assertEquals(clock.instant(), shared.sharedAt)
        }

    @Test
    fun shareOutsideSessionDayFailsAndChangesNothing() =
        runTest {
            respond = { problem(409, "NOT_SESSION_DAY") }
            val cycle = repository.ensureActiveCycle(sessionId)

            assertTrue(repository.share(cycle.id, sessionId).exceptionOrNull() is AppError.NotSessionDay)

            assertEquals(
                NoteShareMode.NONE,
                repository.activeNote
                    .first()
                    ?.cycle
                    ?.shareMode,
            )
        }

    @Test
    fun shareModeWithoutSending() =
        runTest {
            val cycle = repository.ensureActiveCycle(sessionId)

            repository.setShareMode(cycle.id, NoteShareMode.AT_SESSION)

            assertEquals(
                NoteShareMode.AT_SESSION,
                repository.activeNote
                    .first()
                    ?.cycle
                    ?.shareMode,
            )
            assertNull(
                repository.activeNote
                    .first()
                    ?.cycle
                    ?.sharedAt,
            )
            assertEquals(emptyList<Any>(), requests)
        }
}
