package pl.thelpy.feature.moments.describe

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeSensorRepository
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.moments.common.TensionSeries
import pl.thelpy.feature.moments.describe.DescribeMomentUiState.Content
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class DescribeMomentViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = TestClock()
    private val startedAt: Instant = Instant.parse("2026-03-02T07:40:00Z")
    private val toDescribe =
        Moment("m-1", startedAt, MomentSource.WATCH, MomentStatus.TO_DESCRIBE, null, emptySet(), false, "naive-1")
    private val moments = FakeMomentRepository(clock, listOf(toDescribe))
    private val sensors = FakeSensorRepository()

    private fun viewModel(id: String? = toDescribe.id) =
        DescribeMomentViewModel(
            savedStateHandle = SavedStateHandle(if (id == null) emptyMap() else mapOf("momentId" to id)),
            momentRepository = moments,
            sensorRepository = sensors,
            clock = clock,
        )

    @Test
    fun newMoment_showsEmptyDraft_withTimeInWarsaw_andNoChartWithoutWatchData() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test {
                val content = awaitState() as Content
                assertEquals(LocalDate.of(2026, 3, 2), content.date)
                assertEquals(LocalTime.of(8, 40), content.time)
                assertEquals(LocalDate.of(2026, 3, 2), content.today)
                assertEquals(MomentSource.WATCH, content.source)
                assertNull(content.tension)
                assertEquals("", content.description)
                assertTrue(content.feelings.isEmpty())
                assertFalse(content.canSave)
            }
        }

    @Test
    fun unknownOrMissingId_isNotFound() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel("nope").uiState.test { assertEquals(DescribeMomentUiState.NotFound, awaitState()) }
            viewModel(null).uiState.test { assertEquals(DescribeMomentUiState.NotFound, awaitState()) }
        }

    @Test
    fun withBaselineAndWindows_showsTheTensionSeries() =
        runTest(mainDispatcherRule.testDispatcher) {
            sensors.baselineFlow.value = Baseline(startedAt, 40.0, 5.0, 70.0, 4.0, 7)
            sensors.windowsFlow.value =
                (0L until TensionSeries.BUCKETS).map { minute ->
                    SensorWindow(
                        TensionSeries.from(startedAt).plus(Duration.ofMinutes(minute)),
                        40.0,
                        70.0,
                        null,
                        0.1,
                        true,
                    )
                }
            viewModel().uiState.test {
                val tension = (awaitState() as Content).tension
                assertNotNull(tension)
                assertEquals(TensionSeries.BUCKETS, tension?.size)
            }
        }

    @Test
    fun editAndSave_describesTheMomentLocally_andCloses() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("  Spotkanie w pracy  "))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.FeelingToggled(Feelings.UNEASE))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.FeelingToggled(Feelings.FEAR))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.FeelingToggled(Feelings.FEAR))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.TakeToSessionChanged(true))
                    val draft = awaitItem() as Content
                    assertEquals(setOf(Feelings.UNEASE), draft.feelings)
                    assertTrue(draft.takeToSession)
                    assertTrue(draft.canSave)
                    viewModel.onEvent(DescribeMomentEvent.Save)
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            val saved = moments.momentsFlow.value.single()
            assertEquals(MomentStatus.DESCRIBED, saved.status)
            assertEquals("Spotkanie w pracy", saved.description)
            assertEquals(setOf(Feelings.UNEASE), saved.feelings)
            assertTrue(saved.takeToSession)
        }

    @Test
    fun saveWithNothingToSave_doesNothing() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("   "))
                    assertFalse((awaitItem() as Content).canSave)
                    viewModel.onEvent(DescribeMomentEvent.Save)
                    expectNoEvents()
                }
                expectNoEvents()
            }
            assertEquals(
                MomentStatus.TO_DESCRIBE,
                moments.momentsFlow.value
                    .single()
                    .status,
            )
        }

    @Test
    fun later_closesWithoutChanges() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("Coś"))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.Later)
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            assertEquals(toDescribe, moments.momentsFlow.value.single())
        }

    @Test
    fun describedMoment_prefillsTheDraft() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value =
                listOf(
                    toDescribe.copy(
                        status = MomentStatus.DESCRIBED,
                        description = "Tramwaj",
                        feelings = setOf(Feelings.TIREDNESS, "retired-key"),
                        takeToSession = true,
                    ),
                )
            viewModel().uiState.test {
                val content = awaitState() as Content
                assertEquals("Tramwaj", content.description)
                // Unknown keys are kept (D-015) so saving does not drop them.
                assertEquals(setOf(Feelings.TIREDNESS, "retired-key"), content.feelings)
                assertTrue(content.takeToSession)
            }
        }

    @Test
    fun description_isCutAtTheLimit() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitState()
                viewModel.onEvent(
                    DescribeMomentEvent.DescriptionChanged(
                        "a".repeat(DescribeMomentViewModel.DESCRIPTION_LIMIT + 5),
                    ),
                )
                assertEquals(DescribeMomentViewModel.DESCRIPTION_LIMIT, (awaitItem() as Content).description.length)
            }
        }

    /** Skips the initial [DescribeMomentUiState.Loading] (it may or may not be observed before the first value). */
    private suspend fun ReceiveTurbine<DescribeMomentUiState>.awaitState(): DescribeMomentUiState {
        var state = awaitItem()
        while (state == DescribeMomentUiState.Loading) state = awaitItem()
        return state
    }
}
