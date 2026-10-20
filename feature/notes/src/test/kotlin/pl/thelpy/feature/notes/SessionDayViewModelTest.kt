package pl.thelpy.feature.notes

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * T-052 with a [TestClock] on persona P-27 (sessions Thursday 2026-02-26 and 2026-03-05, 17:00 Warsaw): P25 once per
 * session day, the choices, sharing (the only outbound note path) and the archive at session start.
 */
class SessionDayViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock(LocalDateTime.of(2026, 3, 5, 8, 0))
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val moments = FakeMomentRepository(clock)
    private val settings = FakeSettingsRepository()
    private val cycleSync = NoteCycleSync(config, notes, SessionCalendar(clock))

    private fun viewModel() =
        NotesViewModel(
            savedStateHandle = SavedStateHandle(),
            configRepository = config,
            notesRepository = notes,
            momentRepository = moments,
            settingsRepository = settings,
            noteCycleSync = cycleSync,
            clock = clock,
        )

    @Test
    fun notASessionDay_noSheetAndNoCard() =
        runTest(mainDispatcherRule.testDispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 4, 20, 0))
            val viewModel = viewModel()
            viewModel.uiState.test {
                val content = awaitContent()
                viewModel.onEvent(NotesEvent.Opened)
                assertNull(content.sessionDay)
                assertNull(content.sessionSheet)
                expectNoEvents()
            }
            assertNull(settings.settingsFlow.value.sessionDaySheetShownFor)
        }

    @Test
    fun sessionDay_showsTheSheetOnce_onTheFirstOpen() =
        runTest(mainDispatcherRule.testDispatcher) {
            val first = viewModel()
            first.uiState.test {
                val content = awaitContent { it.sessionSheet != null }
                assertEquals(LocalTime.of(17, 0), content.sessionSheet?.startsAt)
                assertEquals(TestData.nextSession.id, content.sessionDay?.sessionId)
                assertEquals(NoteShareMode.NONE, content.sessionDay?.shareMode)

                first.onEvent(NotesEvent.DismissSessionSheet)
                assertNull(awaitContent { it.sessionSheet == null }.sessionSheet)
                first.onEvent(NotesEvent.Opened)
                expectNoEvents()
            }
            assertEquals(TestData.nextSession.id, settings.settingsFlow.value.sessionDaySheetShownFor)

            // A later open the same day (new screen) does not show it again; the card stays to choose later.
            clock.setTo(LocalDateTime.of(2026, 3, 5, 12, 0))
            viewModel().uiState.test {
                val content = awaitContent()
                assertNull(content.sessionSheet)
                assertEquals(TestData.nextSession.id, content.sessionDay?.sessionId)
            }
        }

    @Test
    fun atSessionAndPrivate_onlyStoreTheChoice() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitContent { it.sessionSheet != null }
                viewModel.onEvent(NotesEvent.SessionChoice(NoteShareMode.AT_SESSION))
                val atSession = awaitContent { it.sessionDay?.shareMode == NoteShareMode.AT_SESSION }
                assertNull(atSession.sessionSheet)

                viewModel.onEvent(NotesEvent.OpenSessionSheet)
                awaitContent { it.sessionSheet != null }
                viewModel.onEvent(NotesEvent.SessionChoice(NoteShareMode.PRIVATE))
                val private = awaitContent { it.sessionDay?.shareMode == NoteShareMode.PRIVATE }
                assertNull(private.sessionSheet)
            }
            assertTrue(notes.shared.calls.isEmpty())
        }

    @Test
    fun share_sendsOnlySectionsAndItems_includingTheUnsavedDraft() =
        runTest(mainDispatcherRule.testDispatcher) {
            val momentAt = Instant.parse("2026-03-03T08:12:00Z") // Tuesday 09:12 Warsaw
            moments.momentsFlow.value =
                listOf(
                    Moment(
                        "m-1",
                        momentAt,
                        MomentSource.WATCH,
                        MomentStatus.DESCRIBED,
                        "Telefon od szefa",
                        setOf(Feelings.ANGER),
                        true,
                        "naive-1",
                    ),
                )
            val takeToSession = TakeToSession(notes, cycleSync)
            takeToSession.addMoment("m-1", "Moment z zegarka")
            takeToSession.addFeelings(mapOf(Feelings.UNEASE to "niepokój"))
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            notes.saveSection("feelings", "Jakie uczucia były obecne", "   ")

            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitContent { it.sessionSheet != null }
                    // Typed a moment ago: still in the 500 ms debounce when sharing.
                    viewModel.onEvent(NotesEvent.SectionChanged("talk", "O czym chcę porozmawiać", "Granice"))
                    viewModel.onEvent(NotesEvent.SessionChoice(NoteShareMode.SHARED))
                    val shared = awaitContent { it.sessionDay?.shareMode == NoteShareMode.SHARED }
                    assertNull(shared.sessionSheet)
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(NotesEffect.Shared, awaitItem())
            }

            val (sessionId, payload) = notes.shared.calls.single()
            assertEquals(TestData.nextSession.id, sessionId)
            assertEquals(
                listOf("talk" to "Granice", "week" to "Dużo pracy"),
                payload.sections.map { it.key to it.text },
            )
            assertEquals(listOf("Moment z zegarka", "niepokój"), payload.items.map { it.label })
            // Nothing of the moment itself: no time, no description, no feelings chosen for it.
            val sent = payload.toString()
            listOf("Telefon", "09:12", "08:12", "2026-03-03", Feelings.ANGER).forEach { assertFalse(it in sent) }
        }

    @Test
    fun share_notSessionDayOnTheServer_keepsTheSheetAndTheChoiceOpen() =
        runTest(mainDispatcherRule.testDispatcher) {
            notes.shareFailure = AppError.NotSessionDay()
            assertShareFails(NotesEffect.ShareNotSessionDay)
        }

    @Test
    fun share_offline_keepsTheSheetToTryAgain() =
        runTest(mainDispatcherRule.testDispatcher) {
            notes.shareFailure = AppError.Network()
            assertShareFails(NotesEffect.ShareFailed)
        }

    private suspend fun assertShareFails(expected: NotesEffect) {
        val viewModel = viewModel()
        viewModel.effect.test {
            viewModel.uiState.test {
                awaitContent { it.sessionSheet != null }
                viewModel.onEvent(NotesEvent.SessionChoice(NoteShareMode.SHARED))
                val after = awaitContent { it.sessionSheet?.sharing == false }
                assertEquals(NoteShareMode.NONE, after.sessionDay?.shareMode)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(expected, awaitItem())
        }
    }

    @Test
    fun atSessionStart_theCycleIsArchived_andANewOneStarts() =
        runTest(mainDispatcherRule.testDispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 16, 30))
            val viewModel = viewModel()
            viewModel.uiState.test {
                val before = awaitContent { it.sessionDay != null }
                viewModel.onEvent(NotesEvent.DismissSessionSheet)
                notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
                awaitContent { c -> c.sections.any { it.text == "Dużo pracy" } }

                clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 0))
                viewModel.onEvent(NotesEvent.Opened)
                val after = awaitContent { it.cycleId != before.cycleId }

                assertNotEquals(before.cycleId, after.cycleId)
                assertNull(after.sessionDay)
                assertNull(after.sessionSheet)
                assertTrue(after.sections.all { it.text.isEmpty() })
                assertEquals(listOf(LocalDate.of(2026, 3, 5)), after.archive.map { it.sessionDate })
                cancelAndIgnoreRemainingEvents()
            }
            val archived = notes.notesFlow.value.single { !it.cycle.isActive }
            assertEquals(listOf("Dużo pracy"), archived.sections.map { it.text })
        }

    @Test
    fun endedTherapy_hasNoSessionDay() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            viewModel().uiState.test {
                val content = awaitContent()
                assertNull(content.sessionDay)
                assertNull(content.sessionSheet)
            }
        }

    private suspend fun ReceiveTurbine<NotesUiState>.awaitContent(
        predicate: (NotesUiState.Content) -> Boolean = { it.cycleId != null },
    ): NotesUiState.Content {
        while (true) {
            val state = awaitItem()
            if (state is NotesUiState.Content && predicate(state)) return state
        }
    }
}
