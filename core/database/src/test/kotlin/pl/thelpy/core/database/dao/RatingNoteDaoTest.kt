package pl.thelpy.core.database.dao

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.database.DatabaseTest
import pl.thelpy.core.database.model.NoteCycleEntity
import pl.thelpy.core.database.model.NoteItemEntity
import pl.thelpy.core.database.model.NoteSectionEntity
import pl.thelpy.core.database.model.RatingEntity
import pl.thelpy.core.database.model.ShareMode
import pl.thelpy.core.model.Feelings
import java.time.LocalDate

class RatingNoteDaoTest : DatabaseTest() {
    private val monday = LocalDate.of(2026, 3, 2)

    @Test
    fun ratingIsSavedWithFeelingsAndReplaced() =
        runTest {
            val dao = db.ratingDao()
            dao.save(
                RatingEntity(monday, face = 3, createdAt = T0, updatedAt = T0),
                setOf(Feelings.CALM, Feelings.TIREDNESS),
            )

            val saved = dao.observe(monday).first()
            assertEquals(3, saved?.rating?.face)
            assertEquals(setOf(Feelings.CALM, Feelings.TIREDNESS), saved?.feelings?.map { it.feeling }?.toSet())

            dao.save(RatingEntity(monday, face = 4, createdAt = T0, updatedAt = t0Plus(60)), setOf(Feelings.JOY))

            val replaced = dao.observe(monday).first()
            assertEquals(4, replaced?.rating?.face)
            assertEquals(t0Plus(60), replaced?.rating?.updatedAt)
            assertEquals(listOf(Feelings.JOY), replaced?.feelings?.map { it.feeling })
        }

    @Test
    fun ratingsBetweenDatesAndCascadeDelete() =
        runTest {
            val dao = db.ratingDao()
            (1..9).forEach { day ->
                val date = LocalDate.of(2026, 3, day)
                dao.save(RatingEntity(date, face = 1 + day % 5, createdAt = T0, updatedAt = T0), setOf(Feelings.CALM))
            }

            val week = dao.observeBetween(monday, monday.plusDays(6)).first()
            assertEquals((2..8).map { LocalDate.of(2026, 3, it) }, week.map { it.rating.date })

            assertEquals(1, dao.delete(monday))
            assertNull(dao.observe(monday).first())
            assertNull(dao.get(monday))
            // Feelings of the deleted day are gone (cascade): saving it again without feelings leaves none.
            dao.save(RatingEntity(monday, face = 2, createdAt = T0, updatedAt = T0), emptySet())
            assertEquals(emptyList<Any>(), dao.observe(monday).first()?.feelings)
        }

    @Test
    fun newCycleArchivesTheActiveOne() =
        runTest {
            val dao = db.noteCycleDao()
            val first = NoteCycleEntity("cycle-1", sessionId = "session-1", startedAt = T0)
            val second = NoteCycleEntity("cycle-2", sessionId = "session-2", startedAt = t0Plus(3_600))

            dao.startNewCycle(first, archivedAt = T0)
            assertEquals(first, dao.observeActive().first())

            dao.startNewCycle(second, archivedAt = t0Plus(3_600))

            assertEquals(second, dao.getActive())
            assertEquals(listOf(first.copy(archivedAt = t0Plus(3_600))), dao.observeArchived().first())
        }

    @Test
    fun shareModeIsUpdated() =
        runTest {
            val dao = db.noteCycleDao()
            dao.startNewCycle(NoteCycleEntity("cycle-1", sessionId = null, startedAt = T0), archivedAt = T0)

            assertEquals(1, dao.updateShareMode("cycle-1", ShareMode.SHARED, t0Plus(10)))

            val active = dao.getActive()
            assertEquals(ShareMode.SHARED, active?.shareMode)
            assertEquals(t0Plus(10), active?.sharedAt)
        }

    @Test
    fun sectionsAndItemsBelongToACycle() =
        runTest {
            db.noteCycleDao().startNewCycle(NoteCycleEntity("cycle-1", null, T0), archivedAt = T0)
            val dao = db.noteContentDao()
            val section = NoteSectionEntity("cycle-1", "week", "Co się wydarzyło w tym tygodniu", "Spokojnie", T0)
            dao.upsertSection(section)
            dao.upsertSection(section.copy(text = "Spokojnie, z jednym trudnym dniem", updatedAt = t0Plus(5)))
            val momentItem = NoteItemEntity("item-1", "cycle-1", "moment-1", null, "Moment z 10:15", T0)
            val feelingItem = NoteItemEntity("item-2", "cycle-1", null, Feelings.FEAR, "lęk", t0Plus(1))
            dao.insertItem(momentItem)
            dao.insertItem(feelingItem)

            assertEquals(
                listOf("Spokojnie, z jednym trudnym dniem"),
                dao.observeSections("cycle-1").first().map { it.text },
            )
            assertEquals(listOf(momentItem, feelingItem), dao.observeItems("cycle-1").first())

            assertEquals(1, dao.deleteItemsForMoment("moment-1"))
            assertEquals(listOf(feelingItem), dao.observeItems("cycle-1").first())
            assertEquals(1, dao.deleteItem("item-2"))
            assertEquals(emptyList<NoteItemEntity>(), dao.observeItems("cycle-1").first())
        }
}
