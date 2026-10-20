package pl.thelpy.feature.notes

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeTaskRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.notes.preview.PreviewSchedule
import pl.thelpy.feature.notes.preview.SessionPreviewUiState
import pl.thelpy.feature.notes.preview.SessionPreviewViewModel
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * T-054 session-day edge cases on P24/P25 (and P27) with a [TestClock]: DST days, two sessions in one week and in one
 * day, a cancelled session, therapy ended mid-cycle.
 */
class SessionDayEdgeCasesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock(LocalDateTime.of(2026, 3, 2, 8, 0))
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val moments = FakeMomentRepository(clock)
    private val settings = FakeSettingsRepository()

    private fun viewModel(viewModelClock: TestClock = clock) =
        NotesViewModel(
            savedStateHandle = SavedStateHandle(),
            configRepository = config,
            notesRepository = notes,
            momentRepository = moments,
            settingsRepository = settings,
            noteCycleSync = NoteCycleSync(config, notes, SessionCalendar(viewModelClock)),
            clock = viewModelClock,
        )

    @Test
    fun dstDays_theSheetShowsTheLocalTime_andTheCardEndsAtTheLocalStart() =
        runTest(mainDispatcherRule.testDispatcher) {
            for ((id, day) in listOf(
                "spring" to LocalDateTime.of(2026, 3, 29, 8, 0),
                "autumn" to LocalDateTime.of(2026, 10, 25, 8, 0),
            )) {
                val session = session(id, day.withHour(17))
                useSessions(session)
                clock.setTo(day)
                val viewModel = viewModel()
                viewModel.uiState.test {
                    val content = awaitContent { it.sessionSheet != null }
                    assertEquals(LocalTime.of(17, 0), content.sessionSheet?.startsAt)
                    viewModel.onEvent(NotesEvent.SessionChoice(NoteShareMode.PRIVATE))
                    awaitContent { it.sessionSheet == null }

                    clock.setTo(day.withHour(16).withMinute(59))
                    viewModel.onEvent(NotesEvent.Opened)
                    clock.setTo(day.withHour(17))
                    viewModel.onEvent(NotesEvent.Opened)
                    assertNull(awaitContent { it.sessionDay == null }.sessionDay)
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun aPhoneInAnotherTimeZone_stillSeesTheWarsawSessionDay() =
        runTest(mainDispatcherRule.testDispatcher) {
            // 23:30 UTC on Wednesday is already Thursday 00:30 in Warsaw: the session day of the 17:00 session.
            val utcClock = TestClock(Instant.parse("2026-03-04T23:30:00Z"), ZoneOffset.UTC)
            viewModel(utcClock).uiState.test {
                val content = awaitContent { it.sessionSheet != null }
                assertEquals(TestData.nextSession.id, content.sessionDay?.sessionId)
                assertEquals(LocalTime.of(17, 0), content.sessionSheet?.startsAt)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun twoSessionsInOneWeek_eachSessionDayHasItsOwnSheetAndChoice() =
        runTest(mainDispatcherRule.testDispatcher) {
            val monday = session("mon", LocalDateTime.of(2026, 3, 2, 17, 0))
            val thursday = session("thu", LocalDateTime.of(2026, 3, 5, 17, 0))
            useSessions(TestData.previousSession, monday, thursday)

            val first = viewModel()
            first.uiState.test {
                assertEquals(monday.id, awaitContent { it.sessionSheet != null }.sessionDay?.sessionId)
                first.onEvent(NotesEvent.SessionChoice(NoteShareMode.SHARED))
                awaitContent { it.sessionDay?.shareMode == NoteShareMode.SHARED }
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(
                monday.id,
                notes.shared.calls
                    .single()
                    .first,
            )

            // Tuesday: a new cycle for Thursday, no session day.
            clock.setTo(LocalDateTime.of(2026, 3, 3, 9, 0))
            viewModel().uiState.test {
                val content = awaitContent { it.archive.isNotEmpty() }
                assertNull(content.sessionDay)
                assertNull(content.sessionSheet)
                cancelAndIgnoreRemainingEvents()
            }

            // Thursday: the sheet again, for Thursday, with nothing chosen yet.
            clock.setTo(LocalDateTime.of(2026, 3, 5, 9, 0))
            viewModel().uiState.test {
                val content = awaitContent { it.sessionSheet != null }
                assertEquals(thursday.id, content.sessionDay?.sessionId)
                assertEquals(NoteShareMode.NONE, content.sessionDay?.shareMode)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(thursday.id, settings.settingsFlow.value.sessionDaySheetShownFor)
        }

    @Test
    fun twoSessionsOnOneDay_afterTheFirstStarts_theSecondHasTheCard() =
        runTest(mainDispatcherRule.testDispatcher) {
            val morning = session("am", LocalDateTime.of(2026, 3, 5, 10, 0))
            val afternoon = session("pm", LocalDateTime.of(2026, 3, 5, 17, 0))
            useSessions(morning, afternoon)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 12, 0))

            viewModel().uiState.test {
                val content = awaitContent { it.sessionSheet != null }
                assertEquals(afternoon.id, content.sessionDay?.sessionId)
                assertEquals(LocalTime.of(17, 0), content.sessionDay?.startsAt)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun cancelledSession_noSheetOnItsDay_andTheNextSessionDayAsksAgainDespiteAnEarlierShare() =
        runTest(mainDispatcherRule.testDispatcher) {
            val next = session("next-week", LocalDateTime.of(2026, 3, 12, 17, 0))
            useSessions(TestData.previousSession, TestData.nextSession, next)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 9, 0))
            val sharedOnTheDay = viewModel()
            sharedOnTheDay.uiState.test {
                awaitContent { it.sessionSheet != null }
                sharedOnTheDay.onEvent(NotesEvent.SessionChoice(NoteShareMode.SHARED))
                awaitContent { it.sessionDay?.shareMode == NoteShareMode.SHARED }
                cancelAndIgnoreRemainingEvents()
            }

            // Cancelled later that day: no card on the rest of the day, no archive.
            useSessions(TestData.previousSession, next)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 12, 0))
            viewModel().uiState.test {
                val content = awaitContent { it.cycleId != null }
                assertNull(content.sessionDay)
                assertNull(content.sessionSheet)
                assertTrue(content.archive.isEmpty())
                cancelAndIgnoreRemainingEvents()
            }

            // The next session day: the same note, asked again (the share went to the cancelled session).
            clock.setTo(LocalDateTime.of(2026, 3, 12, 9, 0))
            viewModel().uiState.test {
                val content = awaitContent { it.sessionSheet != null }
                assertEquals(next.id, content.sessionDay?.sessionId)
                assertEquals(NoteShareMode.NONE, content.sessionDay?.shareMode)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun therapyEndedMidCycle_onTheSessionDay_noSheet_readOnly_andThePreviewHasNoSession() =
        runTest(mainDispatcherRule.testDispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 3, 9, 0))
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            clock.setTo(LocalDateTime.of(2026, 3, 5, 9, 0))

            val viewModel = viewModel()
            viewModel.uiState.test {
                val content = awaitContent { it.cycleId != null }
                assertTrue(content.readOnly)
                assertNull(content.sessionDay)
                assertNull(content.sessionSheet)
                viewModel.onEvent(NotesEvent.SectionChanged("week", "Co się wydarzyło w tym tygodniu", "Zmiana"))
                viewModel.onEvent(NotesEvent.OpenSessionSheet)
                expectNoEvents()
                assertEquals("Dużo pracy", content.sections.first { it.key == "week" }.text)
            }
            assertNull(settings.settingsFlow.value.sessionDaySheetShownFor)

            val preview =
                SessionPreviewViewModel(
                    config,
                    notes,
                    moments,
                    FakeTaskRepository(TestData.tasks),
                    settings,
                    NoteCycleSync(config, notes, SessionCalendar(clock)),
                    clock,
                )
            preview.uiState.test {
                var state = awaitItem()
                while (state !is SessionPreviewUiState.Content) state = awaitItem()
                assertEquals(PreviewSchedule.Ended, state.schedule)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun useSessions(vararg sessions: Session) {
        config.configFlow.value = TestData.config.copy(sessions = sessions.toList())
    }

    private fun session(
        id: String,
        startsAt: LocalDateTime,
    ): Session = Session(id, startsAt.atZone(WARSAW_ZONE).toInstant(), durationMinutes = 50)

    private suspend fun ReceiveTurbine<NotesUiState>.awaitContent(
        predicate: (NotesUiState.Content) -> Boolean,
    ): NotesUiState.Content {
        while (true) {
            val state = awaitItem()
            if (state is NotesUiState.Content && predicate(state)) return state
        }
    }
}
