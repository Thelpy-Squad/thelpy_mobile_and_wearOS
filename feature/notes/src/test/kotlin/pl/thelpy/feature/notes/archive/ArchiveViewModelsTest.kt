package pl.thelpy.feature.notes.archive

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.notes.ArchivedCycleUi
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** T-053 P26: the archive list and the read-only detail of a past cycle, from local data only. */
class ArchiveViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock(LocalDateTime.of(2026, 3, 5, 10, 0))
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val moment =
        Moment(
            "m-1",
            Instant.parse("2026-03-03T08:12:00Z"),
            MomentSource.WATCH,
            MomentStatus.DESCRIBED,
            "Telefon od szefa",
            emptySet(),
            takeToSession = true,
            detectorVersion = null,
        )
    private val moments = FakeMomentRepository(clock, listOf(moment))

    private fun detail(cycleId: String?) =
        ArchivedCycleViewModel(
            savedStateHandle =
                SavedStateHandle(cycleId?.let { mapOf(ArchivedCycleViewModel.CYCLE_ID_KEY to it) }.orEmpty()),
            configRepository = config,
            notesRepository = notes,
            momentRepository = moments,
            clock = clock,
        )

    /** A shared cycle for the 5 March session, archived at 17:00. */
    private suspend fun archivedCycle(): String {
        val cycle = notes.ensureActiveCycle(TestData.nextSession.id)
        notes.saveSection("breathing", "Jak poszło ćwiczenie oddechu", "Trzy wieczory")
        notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
        notes.saveSection("feelings", "Jakie uczucia były obecne", "  ")
        notes.addItem(momentId = moment.id, feeling = null, label = "Wt 09:12 · Telefon od szefa")
        notes.setShareMode(cycle.id, NoteShareMode.SHARED)
        clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 0))
        notes.startNewCycle(sessionId = null)
        return cycle.id
    }

    @Test
    fun list_showsArchivedCyclesByTheirSessionDate() =
        runTest(mainDispatcherRule.testDispatcher) {
            val id = archivedCycle()

            ArchiveViewModel(config, notes).uiState.test {
                var state = awaitItem()
                if (state is ArchiveUiState.Loading) state = awaitItem()
                assertEquals(
                    ArchiveUiState.Content(listOf(ArchivedCycleUi(id, LocalDate.of(2026, 3, 5)))),
                    state,
                )
            }
        }

    @Test
    fun detail_showsTheWrittenSectionsInConfigOrder_withTheItemsAndTheirLocalMoment() =
        runTest(mainDispatcherRule.testDispatcher) {
            val id = archivedCycle()

            detail(id).uiState.test {
                var state = awaitItem()
                if (state is ArchivedCycleUiState.Loading) state = awaitItem()
                val content = state as ArchivedCycleUiState.Content

                assertEquals(LocalDate.of(2026, 3, 5), content.sessionDate)
                assertEquals(NoteShareMode.SHARED, content.shareMode)
                assertEquals(listOf("week", "talk", "breathing"), content.sections.map { it.key })
                assertEquals(listOf("Dużo pracy", "", "Trzy wieczory"), content.sections.map { it.text })
                val item = content.sections[1].items.single()
                assertEquals("Telefon od szefa", item.momentDescription)
                assertEquals(LocalTime.of(9, 12), item.momentTime)
                assertEquals("O czym chcę porozmawiać", content.sections[1].title)
            }
        }

    @Test
    fun detail_ofTheActiveOrAnUnknownCycle_isNotFound() =
        runTest(mainDispatcherRule.testDispatcher) {
            val active = notes.ensureActiveCycle(TestData.nextSession.id)

            for (id in listOf(active.id, "missing", null)) {
                detail(id).uiState.test {
                    var state = awaitItem()
                    if (state is ArchivedCycleUiState.Loading) state = awaitItem()
                    assertEquals(ArchivedCycleUiState.NotFound, state)
                }
            }
        }

    @Test
    fun aCycleWhoseSessionWasRemoved_isDatedByTheDayItWasArchived() =
        runTest(mainDispatcherRule.testDispatcher) {
            val id = archivedCycle()
            config.configFlow.value = TestData.config.copy(sessions = listOf(TestData.previousSession))
            clock.setTo(LocalDateTime.of(2026, 3, 9, 9, 0))

            detail(id).uiState.test {
                var state = awaitItem()
                if (state is ArchivedCycleUiState.Loading) state = awaitItem()
                assertEquals(LocalDate.of(2026, 3, 5), (state as ArchivedCycleUiState.Content).sessionDate)
            }
        }
}
