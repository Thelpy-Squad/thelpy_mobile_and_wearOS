package pl.thelpy.feature.notes

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.NoteItemKind
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.time.LocalTime

class NotesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val moments = FakeMomentRepository(clock)

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        NotesViewModel(
            savedStateHandle = savedState,
            configRepository = config,
            notesRepository = notes,
            momentRepository = moments,
            settingsRepository = FakeSettingsRepository(),
            noteCycleSync = NoteCycleSync(config, notes, SessionCalendar(clock)),
            clock = clock,
        )

    @Test
    fun opening_createsTheActiveCycle_forTheNextSession() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test {
                val content = awaitContent()
                val active = notes.activeNote.first()
                assertEquals(TestData.nextSession.id, active?.cycle?.sessionId)
                assertEquals(active?.cycle?.id, content.cycleId)
            }
        }

    @Test
    fun sections_followTheConfigOrder_customSectionIsMarked() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test {
                val sections = awaitContent().sections
                assertEquals(listOf("week", "feelings", "talk", "breathing"), sections.map { it.key })
                assertEquals("Jak poszło ćwiczenie oddechu", sections.last().title)
                assertTrue(sections.last().custom)
                assertFalse(sections.first().custom)
            }
        }

    @Test
    fun withoutConfigSections_theThreeDefaultsAreShown() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(noteSections = emptyList())
            viewModel().uiState.test {
                val sections = awaitContent().sections
                assertEquals(listOf("week", "feelings", "talk"), sections.map { it.key })
                assertTrue(sections.all { it.title == null && !it.custom })
            }
        }

    @Test
    fun autosave_persistsTheTextAfter500msOfQuiet() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(NotesEvent.SectionChanged("week", WEEK_TITLE, "Dużo"))
                advanceTimeBy(300)
                viewModel.onEvent(NotesEvent.SectionChanged("week", WEEK_TITLE, "Dużo pracy"))
                assertEquals("Dużo pracy", awaitContent { it.sections.first().text == "Dużo pracy" }.sections[0].text)

                advanceTimeBy(NotesViewModel.AUTOSAVE_DELAY_MS - 1)
                runCurrent()
                assertTrue(storedSections().isEmpty())

                advanceTimeBy(2)
                runCurrent()
                val stored = storedSections().single()
                assertEquals("week", stored.key)
                assertEquals(WEEK_TITLE, stored.title)
                assertEquals("Dużo pracy", stored.text)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun autosave_survivesANewViewModel() =
        runTest(mainDispatcherRule.testDispatcher) {
            val first = viewModel()
            first.uiState.test {
                awaitContent()
                first.onEvent(NotesEvent.SectionChanged("breathing", "Jak poszło ćwiczenie oddechu", "Trzy razy"))
                advanceTimeBy(NotesViewModel.AUTOSAVE_DELAY_MS + 1)
                cancelAndIgnoreRemainingEvents()
            }
            viewModel().uiState.test {
                val section = awaitContent { c -> c.sections.any { it.text.isNotEmpty() } }.sections.last()
                assertEquals("breathing", section.key)
                assertEquals("Trzy razy", section.text)
            }
        }

    @Test
    fun hiding_theScreen_savesPendingEditsAtOnce() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(NotesEvent.SectionChanged("talk", "O czym chcę porozmawiać", "Granice"))
                viewModel.onEvent(NotesEvent.Hidden)
                runCurrent()
                assertEquals(listOf("Granice"), storedSections().map { it.text })

                // The cancelled debounce does not save a second time.
                advanceTimeBy(NotesViewModel.AUTOSAVE_DELAY_MS * 2)
                assertEquals(1, storedSections().size)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun takeToSessionItems_areShownInTheTalkSection_withLocalMomentDetails() =
        runTest(mainDispatcherRule.testDispatcher) {
            val startedAt = Instant.parse("2026-02-24T08:12:00Z")
            moments.momentsFlow.value =
                listOf(
                    Moment(
                        "m-1",
                        startedAt,
                        MomentSource.WATCH,
                        MomentStatus.DESCRIBED,
                        "Telefon",
                        emptySet(),
                        true,
                        null,
                    ),
                )
            notes.addItem(momentId = "m-1", feeling = null, label = "Moment z zegarka")
            notes.addItem(momentId = null, feeling = Feelings.UNEASE, label = "niepokój")
            viewModel().uiState.test {
                val sections = awaitContent { c -> c.sections.any { it.items.isNotEmpty() } }.sections
                val talk = sections.single { it.items.isNotEmpty() }
                assertEquals("talk", talk.key)
                val (moment, feeling) = talk.items
                assertEquals(NoteItemKind.MOMENT, moment.kind)
                assertEquals(LocalTime.of(9, 12), moment.momentTime)
                assertEquals("Telefon", moment.momentDescription)
                assertEquals(NoteItemKind.FEELING, feeling.kind)
                assertEquals("niepokój", feeling.label)
                assertNull(feeling.momentTime)
            }
        }

    @Test
    fun tabs_followTheWidgets_andTheRequestedTab() =
        runTest(mainDispatcherRule.testDispatcher) {
            val savedState = SavedStateHandle(mapOf(NotesViewModel.TAB_KEY to NotesTab.MOMENTS.name))
            val viewModel = viewModel(savedState)
            viewModel.uiState.test {
                val content = awaitContent()
                assertEquals(listOf(NotesTab.NOTE, NotesTab.MOMENTS, NotesTab.ARCHIVE), content.tabs)
                assertEquals(NotesTab.MOMENTS, content.selectedTab)

                viewModel.onEvent(NotesEvent.TabSelected(NotesTab.ARCHIVE))
                assertEquals(NotesTab.ARCHIVE, awaitContent { it.selectedTab == NotesTab.ARCHIVE }.selectedTab)

                config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.MOMENTS))
                val momentsOnly = awaitContent { it.tabs.size == 1 }
                assertEquals(listOf(NotesTab.MOMENTS), momentsOnly.tabs)
                assertEquals(NotesTab.MOMENTS, momentsOnly.selectedTab)
            }
        }

    @Test
    fun endedTherapy_isReadOnly_andIgnoresEdits() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            val viewModel = viewModel()
            viewModel.uiState.test {
                assertTrue(awaitContent().readOnly)
                viewModel.onEvent(NotesEvent.SectionChanged("week", WEEK_TITLE, "Nowy tekst"))
                advanceTimeBy(NotesViewModel.AUTOSAVE_DELAY_MS + 1)
                assertTrue(storedSections().isEmpty())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun archivedCycles_areListedWithTheirSessionDate() =
        runTest(mainDispatcherRule.testDispatcher) {
            notes.ensureActiveCycle(TestData.previousSession.id)
            notes.startNewCycle(TestData.nextSession.id)
            viewModel().uiState.test {
                val archive = awaitContent { it.archive.isNotEmpty() }.archive.single()
                assertEquals(java.time.LocalDate.of(2026, 2, 26), archive.sessionDate)
            }
        }

    private suspend fun storedSections() =
        notes.activeNote
            .first()
            ?.sections
            .orEmpty()

    private suspend fun ReceiveTurbine<NotesUiState>.awaitContent(
        predicate: (NotesUiState.Content) -> Boolean = { it.cycleId != null },
    ): NotesUiState.Content {
        while (true) {
            val state = awaitItem()
            if (state is NotesUiState.Content && predicate(state)) return state
        }
    }

    private companion object {
        const val WEEK_TITLE = "Co się wydarzyło w tym tygodniu"
    }
}
