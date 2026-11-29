package pl.thelpy.feature.moments.describe

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeSensorRepository
import pl.thelpy.core.testing.fakes.repository.TestData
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
    private val notes = FakeNotesRepository(clock)
    private val config = FakeConfigRepository(TestData.config)

    /** The arousal field test is off unless a test turns it on (the sliders then do not show). */
    private val arousal: ArousalTestRepository = FakeArousalTestRepository(enabled = false)

    private fun viewModel(
        id: String? = toDescribe.id,
        arousalTest: ArousalTestRepository = arousal,
    ) = DescribeMomentViewModel(
        savedStateHandle = SavedStateHandle(if (id == null) emptyMap() else mapOf("momentId" to id)),
        momentRepository = moments,
        sensorRepository = sensors,
        configRepository = config,
        takeToSession = TakeToSession(notes, NoteCycleSync(config, notes, SessionCalendar(clock))),
        clock = clock,
        arousalTest = arousalTest,
    )

    private suspend fun noteItems() =
        notes.activeNote
            .first()
            ?.items
            .orEmpty()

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
    fun afterTheTherapyEnded_theMomentIsReadOnlyAndOnlyBackWorks() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    assertTrue((awaitState() as Content).readOnly)
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("Nowy opis"))
                    viewModel.onEvent(DescribeMomentEvent.FeelingToggled(Feelings.UNEASE))
                    viewModel.onEvent(DescribeMomentEvent.Save(sessionItemLabel = "Moment z zegarka"))
                    expectNoEvents()
                    cancelAndIgnoreRemainingEvents()
                }
                viewModel.onEvent(DescribeMomentEvent.Later)
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            assertEquals(
                MomentStatus.TO_DESCRIBE,
                moments.moments
                    .first()
                    .single()
                    .status,
            )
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
                assertEquals(TensionSeries.BUCKETS, tension?.values?.size)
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
                    viewModel.onEvent(DescribeMomentEvent.Save(SESSION_LABEL))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.TakeToSessionToggled(added = true), awaitItem())
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            val saved = moments.momentsFlow.value.single()
            assertEquals(MomentStatus.DESCRIBED, saved.status)
            assertEquals("Spotkanie w pracy", saved.description)
            assertEquals(setOf(Feelings.UNEASE), saved.feelings)
            assertTrue(saved.takeToSession)
            // T-051: the moment is an item of the active note, labelled by source only.
            val item = noteItems().single()
            assertEquals("m-1", item.momentId)
            assertEquals(SESSION_LABEL, item.label)
        }

    @Test
    fun takeToSessionOff_removesTheItemFromTheActiveNote_only() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value =
                listOf(toDescribe.copy(status = MomentStatus.DESCRIBED, description = "Tramwaj", takeToSession = true))
            // An archived cycle keeps its item (read-only); the active cycle has its own.
            notes.addItem(momentId = "m-1", feeling = null, label = SESSION_LABEL)
            notes.startNewCycle(TestData.nextSession.id)
            notes.addItem(momentId = "m-1", feeling = null, label = SESSION_LABEL)
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    assertTrue((awaitState() as Content).takeToSession)
                    viewModel.onEvent(DescribeMomentEvent.TakeToSessionChanged(false))
                    assertFalse((awaitItem() as Content).takeToSession)
                    viewModel.onEvent(DescribeMomentEvent.Save(SESSION_LABEL))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.TakeToSessionToggled(added = false), awaitItem())
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            assertFalse(
                moments.momentsFlow.value
                    .single()
                    .takeToSession,
            )
            assertTrue(noteItems().isEmpty())
            val archived = notes.notesFlow.value.single { !it.cycle.isActive }
            assertEquals(listOf("m-1"), archived.items.map { it.momentId })
        }

    @Test
    fun undo_restoresTheToggle_andSavingAddsNothing() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("Kolejka"))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.TakeToSessionChanged(true))
                    assertTrue((awaitItem() as Content).takeToSession)
                    viewModel.onEvent(DescribeMomentEvent.UndoTakeToSession)
                    assertFalse((awaitItem() as Content).takeToSession)
                    viewModel.onEvent(DescribeMomentEvent.Save(SESSION_LABEL))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.TakeToSessionToggled(added = true), awaitItem())
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            assertFalse(
                moments.momentsFlow.value
                    .single()
                    .takeToSession,
            )
            assertTrue(noteItems().isEmpty())
        }

    @Test
    fun resavingAMomentAlreadyTaken_doesNotAddItAgain() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value =
                listOf(toDescribe.copy(status = MomentStatus.DESCRIBED, description = "Tramwaj", takeToSession = true))
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("Tramwaj, korek"))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.Save(SESSION_LABEL))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            assertTrue(noteItems().isEmpty())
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
                    viewModel.onEvent(DescribeMomentEvent.Save(SESSION_LABEL))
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

    @Test
    fun withTheTestOff_theSlidersAreHidden_andTheOldRuleApplies() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel()
            viewModel.uiState.test {
                val content = awaitState() as Content
                assertFalse(content.showSliders)
                assertFalse(content.canSave)
                viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("Coś"))
                assertTrue((awaitItem() as Content).canSave)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun withTheTest_saveNeedsBothSliders_andTheDescriptionStaysOptional() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = viewModel(arousalTest = FakeArousalTestRepository(enabled = true))
            viewModel.uiState.test {
                val content = awaitState() as Content
                assertTrue(content.showSliders)
                assertNull(content.arousal)
                assertNull(content.valence)
                assertFalse(content.canSave)
                viewModel.onEvent(DescribeMomentEvent.ArousalChanged(40))
                assertFalse((awaitItem() as Content).canSave)
                viewModel.onEvent(DescribeMomentEvent.ValenceChanged(70))
                val both = awaitItem() as Content
                assertEquals(40, both.arousal)
                assertEquals(70, both.valence)
                assertTrue(both.canSave)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun withTheTest_saveStoresTheSlidersFirst_andThenTheDescription() =
        runTest(mainDispatcherRule.testDispatcher) {
            val arousalTest = FakeArousalTestRepository(enabled = true)
            // The row the detector's prompt would have created for this moment.
            arousalTest.onAlertPrompted(toDescribe.id, startedAt)
            val viewModel = viewModel(arousalTest = arousalTest)
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(DescribeMomentEvent.ArousalChanged(40))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.ValenceChanged(70))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.DescriptionChanged("Tramwaj"))
                    awaitItem()
                    viewModel.onEvent(DescribeMomentEvent.Save(SESSION_LABEL))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(DescribeMomentEffect.Close, awaitItem())
            }
            val row = arousalTest.responses.value.getValue("moment-m-1")
            assertEquals(40, row.arousal)
            assertEquals(70, row.valence)
            assertNotNull(row.answeredAt)
            val saved = moments.momentsFlow.value.single()
            assertEquals(MomentStatus.DESCRIBED, saved.status)
            assertEquals("Tramwaj", saved.description)
        }

    @Test
    fun withTheTest_sliderFieldsArePrefilledFromTheStoredAnswer() =
        runTest(mainDispatcherRule.testDispatcher) {
            val arousalTest = FakeArousalTestRepository(enabled = true)
            arousalTest.onAlertPrompted(toDescribe.id, startedAt)
            arousalTest.answerForMoment(toDescribe.id, arousal = 30, valence = 80)
            viewModel(arousalTest = arousalTest).uiState.test {
                val content = awaitState() as Content
                assertEquals(30, content.arousal)
                assertEquals(80, content.valence)
                assertTrue(content.canSave)
            }
        }

    /** Skips the initial [DescribeMomentUiState.Loading] (it may or may not be observed before the first value). */
    private suspend fun ReceiveTurbine<DescribeMomentUiState>.awaitState(): DescribeMomentUiState {
        var state = awaitItem()
        while (state == DescribeMomentUiState.Loading) state = awaitItem()
        return state
    }

    private companion object {
        const val SESSION_LABEL = "Moment z zegarka"
    }
}
