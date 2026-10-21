package pl.thelpy.feature.moments.detail

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeSensorRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.moments.detail.MomentDetailUiState.Content
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MomentDetailViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()
    private val startedAt: Instant = Instant.parse("2026-03-02T07:40:00Z")
    private val described =
        Moment(
            id = "m-1",
            startedAt = startedAt,
            source = MomentSource.WATCH,
            status = MomentStatus.DESCRIBED,
            description = "Telefon od szefa",
            feelings = setOf(Feelings.UNEASE),
            takeToSession = false,
            detectorVersion = "naive-1",
        )
    private val toDescribe =
        Moment(
            "m-2",
            startedAt.minusSeconds(7_200),
            MomentSource.MANUAL,
            MomentStatus.TO_DESCRIBE,
            null,
            emptySet(),
            false,
            null,
        )
    private val moments = FakeMomentRepository(clock, listOf(described, toDescribe))
    private val sensors = FakeSensorRepository()
    private val notes = FakeNotesRepository(clock)
    private val config = FakeConfigRepository(TestData.config)

    private fun viewModel(id: String?) =
        MomentDetailViewModel(
            savedStateHandle = SavedStateHandle(if (id == null) emptyMap() else mapOf("momentId" to id)),
            momentRepository = moments,
            sensorRepository = sensors,
            takeToSession = TakeToSession(notes, NoteCycleSync(config, notes, SessionCalendar(clock))),
            configRepository = config,
            clock = clock,
        )

    private suspend fun noteItems() =
        notes.activeNote
            .first()
            ?.items
            .orEmpty()

    @Test
    fun afterTheTherapyEnded_theMomentIsReadOnlyAndActionsAreIgnored() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            val viewModel = viewModel(described.id)
            viewModel.uiState.test {
                assertTrue(awaitContent().readOnly)
                viewModel.effect.test {
                    viewModel.onEvent(MomentDetailEvent.Edit)
                    viewModel.onEvent(MomentDetailEvent.DeleteRequested)
                    viewModel.onEvent(
                        MomentDetailEvent.TakeToSessionChanged(added = true, sessionItemLabel = SESSION_LABEL),
                    )
                    expectNoEvents()
                }
                expectNoEvents()
            }
            assertEquals(
                listOf(described.id, toDescribe.id),
                moments.moments
                    .first()
                    .map { it.id }
                    .sorted(),
            )
            assertFalse(
                moments.moments
                    .first()
                    .first { it.id == described.id }
                    .takeToSession,
            )
        }

    @Test
    fun describedMoment_showsItsContent() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel(described.id).uiState.test {
                val content = awaitContent()
                assertEquals(LocalDate.of(2026, 3, 2), content.date)
                assertEquals(LocalTime.of(8, 40), content.time)
                assertEquals(MomentSource.WATCH, content.source)
                assertEquals("Telefon od szefa", content.description)
                assertEquals(setOf(Feelings.UNEASE), content.feelings)
                assertTrue(content.described)
                assertNull(content.tension)
                assertFalse(content.confirmingDelete)
            }
        }

    @Test
    fun notDescribedMoment_isMarkedAsSuch() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel(toDescribe.id).uiState.test {
                val content = awaitContent()
                assertFalse(content.described)
                assertNull(content.description)
                assertEquals(MomentSource.MANUAL, content.source)
            }
        }

    @Test
    fun unknownOrMissingId_isNotFound() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel("nope").uiState.test { assertEquals(MomentDetailUiState.NotFound, awaitNotLoading()) }
            viewModel(null).uiState.test { assertEquals(MomentDetailUiState.NotFound, awaitNotLoading()) }
        }

    @Test
    fun edit_opensP16ForTheMoment() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel(described.id)
            viewModel.uiState.test {
                awaitContent()
                viewModel.effect.test {
                    viewModel.onEvent(MomentDetailEvent.Edit)
                    assertEquals(MomentDetailEffect.OpenEdit(described.id), awaitItem())
                }
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun takeToSession_isSavedKeepingTheDescription() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel(described.id)
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(
                    MomentDetailEvent.TakeToSessionChanged(added = true, sessionItemLabel = SESSION_LABEL),
                )
                assertTrue(awaitContentWhere { it.takeToSession }.takeToSession)
                cancelAndIgnoreRemainingEvents()
            }
            val stored = moments.observeMoment(described.id).first()
            assertEquals("Telefon od szefa", stored?.description)
            assertEquals(setOf(Feelings.UNEASE), stored?.feelings)
            assertEquals(true, stored?.takeToSession)
            // T-051: P18 adds the same note item as P16, labelled by source only (no time, no description).
            val item = noteItems().single()
            assertEquals(described.id, item.momentId)
            assertEquals(SESSION_LABEL, item.label)
        }

    @Test
    fun takeToSessionOff_removesTheItemFromTheActiveNote_only() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value = listOf(described.copy(takeToSession = true), toDescribe)
            // An archived cycle keeps its item (read-only); the active cycle has its own.
            notes.addItem(momentId = described.id, feeling = null, label = SESSION_LABEL)
            notes.startNewCycle(TestData.nextSession.id)
            notes.addItem(momentId = described.id, feeling = null, label = SESSION_LABEL)
            val viewModel = viewModel(described.id)
            viewModel.uiState.test {
                assertTrue(awaitContent().takeToSession)
                viewModel.onEvent(
                    MomentDetailEvent.TakeToSessionChanged(added = false, sessionItemLabel = SESSION_LABEL),
                )
                awaitContentWhere { !it.takeToSession }
                cancelAndIgnoreRemainingEvents()
            }
            assertFalse(moments.observeMoment(described.id).first()?.takeToSession == true)
            assertTrue(noteItems().isEmpty())
            val archived = notes.notesFlow.value.single { !it.cycle.isActive }
            assertEquals(listOf(described.id), archived.items.map { it.momentId })
        }

    @Test
    fun unchangedToggle_leavesTheNoteAlone() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel(described.id)
            viewModel.uiState.test {
                assertFalse(awaitContent().takeToSession)
                viewModel.onEvent(
                    MomentDetailEvent.TakeToSessionChanged(added = false, sessionItemLabel = SESSION_LABEL),
                )
                expectNoEvents()
            }
            assertTrue(noteItems().isEmpty())
        }

    @Test
    fun delete_needsConfirmation_thenRemovesTheMomentAndItsBucketCount() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel(described.id)
            val day = LocalDate.of(2026, 3, 2)
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(MomentDetailEvent.DeleteRequested)
                assertTrue(awaitContentWhere { it.confirmingDelete }.confirmingDelete)
                viewModel.onEvent(MomentDetailEvent.DeleteDismissed)
                assertFalse(awaitContentWhere { !it.confirmingDelete }.confirmingDelete)
                assertEquals(2, moments.moments.first().size)

                viewModel.effect.test {
                    viewModel.onEvent(MomentDetailEvent.DeleteRequested)
                    viewModel.onEvent(MomentDetailEvent.DeleteConfirmed)
                    assertEquals(MomentDetailEffect.Deleted, awaitItem())
                }
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(listOf(toDescribe.id), moments.moments.first().map { it.id })
            val bucket =
                moments.observeBuckets(day, day).first().single {
                    it.partOfDay == PartOfDay.MORNING &&
                        it.source == MomentSource.WATCH
                }
            assertEquals(0, bucket.count)
        }

    private suspend fun ReceiveTurbine<MomentDetailUiState>.awaitNotLoading(): MomentDetailUiState {
        var state = awaitItem()
        while (state == MomentDetailUiState.Loading) state = awaitItem()
        return state
    }

    private suspend fun ReceiveTurbine<MomentDetailUiState>.awaitContent(): Content = awaitNotLoading() as Content

    private suspend fun ReceiveTurbine<MomentDetailUiState>.awaitContentWhere(
        predicate: (Content) -> Boolean,
    ): Content {
        var state = awaitItem()
        while (state !is Content || !predicate(state)) state = awaitItem()
        return state
    }

    private companion object {
        const val SESSION_LABEL = "Moment z zegarka"
    }
}
