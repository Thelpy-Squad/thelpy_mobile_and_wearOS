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
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.PartOfDay
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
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
    private val config = FakeConfigRepository(TestData.config)

    private fun viewModel(id: String?) =
        MomentDetailViewModel(
            savedStateHandle = SavedStateHandle(if (id == null) emptyMap() else mapOf("momentId" to id)),
            momentRepository = moments,
            sensorRepository = sensors,
            configRepository = config,
            clock = clock,
        )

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
                    viewModel.onEvent(MomentDetailEvent.TakeToSessionChanged(added = true))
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
                viewModel.onEvent(MomentDetailEvent.TakeToSessionChanged(added = true))
                assertTrue(awaitContentWhere { it.takeToSession }.takeToSession)
                cancelAndIgnoreRemainingEvents()
            }
            val stored = moments.observeMoment(described.id).first()
            assertEquals("Telefon od szefa", stored?.description)
            assertEquals(setOf(Feelings.UNEASE), stored?.feelings)
            assertEquals(true, stored?.takeToSession)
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
}
