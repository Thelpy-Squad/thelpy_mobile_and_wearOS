package pl.thelpy.feature.notes.preview

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.NoteShareMode
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.FakeTaskRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * T-053 P27 with a [TestClock] on persona P-27 (sessions Thursday 2026-02-26 and 2026-03-05, 17:00 Warsaw): the preview
 * holds exactly the bucket rows the moment-stats upload sends and the shared-note payload builder's output, nothing else.
 */
class SessionPreviewViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock(LocalDateTime.of(2026, 3, 3, 20, 0)) // Tuesday before the session.
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val moments = FakeMomentRepository(clock)
    private val tasks = FakeTaskRepository(TestData.tasks)
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(momentCounters = true)))

    private val breathing = TestData.tasks[0]
    private val sayNo = TestData.tasks[1]

    private fun viewModel() =
        SessionPreviewViewModel(
            configRepository = config,
            notesRepository = notes,
            momentRepository = moments,
            taskRepository = tasks,
            settingsRepository = settings,
            noteCycleSync = NoteCycleSync(config, notes, SessionCalendar(clock)),
            clock = clock,
        )

    @Test
    fun beforeSessionDay_momentsEqualTheUploadedBucketRows_andTheNoteIsNotShown() =
        runTest(mainDispatcherRule.testDispatcher) {
            recordMoments()
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            tasks.complete(breathing.id, LocalDate.of(2026, 3, 2), note = "Spokojniej")
            tasks.complete(breathing.id, LocalDate.of(2026, 2, 20)) // Before the cycle: not in the preview.

            viewModel().uiState.test {
                val content = awaitContent()

                assertEquals(PreviewSchedule.Upcoming(LocalDate.of(2026, 3, 5), LocalTime.of(17, 0)), content.schedule)
                assertEquals(LocalDate.of(2026, 2, 26), content.from)
                assertEquals(LocalDate.of(2026, 3, 3), content.to)
                val uploaded = moments.observeBuckets(content.from, content.to).first().filter { it.count > 0 }
                assertEquals(PreviewMoments.Sent(uploaded), content.moments)
                assertEquals(PreviewNote.NotShared(NoteShareMode.NONE), content.note)
                assertEquals(
                    listOf(breathing.id to listOf(LocalDate.of(2026, 3, 2)), sayNo.id to emptyList()),
                    content.tasks?.map { task -> task.taskId to task.completions.map { it.date } },
                )
                assertEquals(
                    "Spokojniej",
                    content.tasks
                        ?.first()
                        ?.completions
                        ?.single()
                        ?.note,
                )
            }
        }

    @Test
    fun momentDays_groupTheRowsByDayAndPartOfDay_withoutAnyMomentContent() =
        runTest(mainDispatcherRule.testDispatcher) {
            recordMoments()

            viewModel().uiState.test {
                val sent = awaitContent().moments as PreviewMoments.Sent

                assertEquals(
                    listOf(
                        PreviewDayUi(LocalDate.of(2026, 3, 2), listOf(PreviewPartUi(PartOfDay.MORNING, 1, 0))),
                        PreviewDayUi(
                            LocalDate.of(2026, 3, 3),
                            listOf(PreviewPartUi(PartOfDay.MORNING, 2, 0), PreviewPartUi(PartOfDay.AFTERNOON, 0, 1)),
                        ),
                    ),
                    sent.days,
                )
            }
        }

    @Test
    fun aDeletedMoment_leavesAZeroRow_thatThePreviewDoesNotShow() =
        runTest(mainDispatcherRule.testDispatcher) {
            val moment = moments.record(MomentSource.WATCH, Instant.parse("2026-03-02T07:30:00Z"))
            moments.delete(moment.id)

            viewModel().uiState.test {
                assertEquals(PreviewMoments.Sent(emptyList()), awaitContent().moments)
            }
        }

    @Test
    fun withoutTheCounterConsent_noMomentsAreSent() =
        runTest(mainDispatcherRule.testDispatcher) {
            recordMoments()
            settings.update { it.copy(consents = Consents(momentCounters = false)) }

            viewModel().uiState.test {
                assertEquals(PreviewMoments.NotSent, awaitContent().moments)
            }
        }

    @Test
    fun onSessionDay_aSharedNote_isExactlyTheSharePayload() =
        runTest(mainDispatcherRule.testDispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 10, 0))
            val cycle = notes.ensureActiveCycle(TestData.nextSession.id)
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            notes.saveSection("feelings", "Jakie uczucia były obecne", "   ")
            notes.addItem(momentId = "m-1", feeling = null, label = "Wt 09:12 · Telefon od szefa")
            notes.share(cycle.id, TestData.nextSession.id).getOrThrow()

            viewModel().uiState.test {
                val content = awaitContent()

                assertEquals(PreviewSchedule.Today(LocalTime.of(17, 0)), content.schedule)
                assertEquals(PreviewNote.Shared(notes.buildSharePayload(cycle.id)), content.note)
                assertEquals(
                    notes.shared.calls
                        .single()
                        .second,
                    (content.note as PreviewNote.Shared).payload,
                )
            }
        }

    @Test
    fun atSessionOrPrivate_theNoteStaysOnThePhone() =
        runTest(mainDispatcherRule.testDispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 10, 0))
            val cycle = notes.ensureActiveCycle(TestData.nextSession.id)
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            notes.setShareMode(cycle.id, NoteShareMode.AT_SESSION)

            viewModel().uiState.test {
                assertEquals(PreviewNote.NotShared(NoteShareMode.AT_SESSION), awaitContent().note)
                notes.setShareMode(cycle.id, NoteShareMode.PRIVATE)
                val privateNote = PreviewNote.NotShared(NoteShareMode.PRIVATE)
                assertEquals(privateNote, awaitContent { it.note == privateNote }.note)
            }
        }

    @Test
    fun afterTheSessionStarted_thePreviewIsAboutTheNextCycle() =
        runTest(mainDispatcherRule.testDispatcher) {
            clock.setTo(LocalDateTime.of(2026, 3, 5, 10, 0))
            val cycle = notes.ensureActiveCycle(TestData.nextSession.id)
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            notes.share(cycle.id, TestData.nextSession.id).getOrThrow()
            clock.setTo(LocalDateTime.of(2026, 3, 5, 17, 30))

            viewModel().uiState.test {
                val content = awaitContent()

                assertEquals(PreviewSchedule.None, content.schedule) // No session after 5 March in the persona.
                assertEquals(LocalDate.of(2026, 3, 5), content.from)
                assertEquals(PreviewNote.NotShared(NoteShareMode.NONE), content.note)
            }
            assertTrue(notes.archivedCycles.first().any { it.id == cycle.id })
        }

    @Test
    fun widgetsThatAreOff_haveNoPart() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.WELLBEING_RATING))

            viewModel().uiState.test {
                val content = awaitContent()

                assertNull(content.moments)
                assertNull(content.tasks)
                assertNull(content.note)
            }
        }

    @Test
    fun aCompletionOfATaskNoLongerListed_isStillShown() {
        val completion = TaskCompletion("c-1", "gone", LocalDate.of(2026, 3, 2), null)

        val preview = SessionPreviewViewModel.previewTasks(listOf(breathing), listOf(completion))

        assertEquals(
            listOf(
                PreviewTaskUi(breathing.id, breathing.title, emptyList()),
                PreviewTaskUi("gone", null, listOf(completion)),
            ),
            preview,
        )
    }

    /** Monday morning (watch), Tuesday morning ×2 (watch), Tuesday afternoon (manual). */
    private suspend fun recordMoments() {
        moments.record(MomentSource.WATCH, Instant.parse("2026-03-02T07:30:00Z"))
        moments.record(MomentSource.WATCH, Instant.parse("2026-03-03T08:12:00Z"))
        moments.record(MomentSource.WATCH, Instant.parse("2026-03-03T08:40:00Z"))
        moments.record(MomentSource.MANUAL, Instant.parse("2026-03-03T13:32:00Z"))
    }

    private suspend fun ReceiveTurbine<SessionPreviewUiState>.awaitContent(
        predicate: (SessionPreviewUiState.Content) -> Boolean = { true },
    ): SessionPreviewUiState.Content {
        while (true) {
            val state = awaitItem()
            if (state is SessionPreviewUiState.Content && predicate(state)) return state
        }
    }
}
