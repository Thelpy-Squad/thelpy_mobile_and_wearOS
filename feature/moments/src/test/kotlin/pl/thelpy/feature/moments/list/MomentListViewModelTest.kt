package pl.thelpy.feature.moments.list

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Baseline
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeSensorRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class MomentListViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // Monday 2026-03-02 09:00 Warsaw.
    private val clock = TestClock()
    private val today = LocalDate.of(2026, 3, 2)

    // Sunday 23:30 Warsaw is still Sunday although it is 22:30 UTC.
    private val sundayLate =
        moment(
            "m-1",
            "2026-03-01T22:30:00Z",
            MomentStatus.DESCRIBED,
            description = "Telefon",
            feelings = setOf(Feelings.FEAR),
        )
    private val mondayMorning = moment("m-2", "2026-03-02T06:15:00Z", MomentStatus.DESCRIBED, takeToSession = true)
    private val mondayLater = moment("m-3", "2026-03-02T07:40:00Z", MomentStatus.TO_DESCRIBE)

    private val moments = FakeMomentRepository(clock)
    private val settings = FakeSettingsRepository()
    private val config = FakeConfigRepository(TestData.config)
    private val sensors = FakeSensorRepository().apply { baselineFlow.value = baseline() }

    private fun viewModel() = MomentListViewModel(moments, settings, config, sensors, clock)

    @Test
    fun noMoments_isEmpty() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel().uiState.test { assertEquals(MomentListUiState.Empty(learning = null), awaitState()) }
        }

    @Test
    fun somethingToDescribe_defaultsToTheToDescribeFilter() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value = listOf(sundayLate, mondayMorning, mondayLater)
            viewModel().uiState.test {
                val content = awaitState() as MomentListUiState.Content
                assertEquals(MomentFilter.TO_DESCRIBE, content.filter)
                assertEquals(1, content.toDescribeCount)
                assertEquals(listOf(today), content.days.map { it.date })
                assertEquals(
                    listOf("m-3"),
                    content.days
                        .single()
                        .moments
                        .map { it.id },
                )
                assertEquals(today, content.today)
            }
        }

    @Test
    fun allFilter_groupsByWarsawDay_newestFirst() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value = listOf(sundayLate, mondayMorning, mondayLater)
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitState()
                viewModel.onEvent(MomentListEvent.FilterSelected(MomentFilter.ALL))
                val content = awaitItem() as MomentListUiState.Content
                assertEquals(MomentFilter.ALL, content.filter)
                assertEquals(listOf(today, today.minusDays(1)), content.days.map { it.date })
                assertEquals(listOf("m-3", "m-2"), content.days[0].moments.map { it.id })
                val sunday = content.days[1].moments.single()
                assertEquals(LocalTime.of(23, 30), sunday.time)
                assertEquals("Telefon", sunday.description)
                assertEquals(setOf(Feelings.FEAR), sunday.feelings)
            }
        }

    @Test
    fun everythingDescribed_defaultsToAll_butTheChoiceIsKept() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value = listOf(sundayLate, mondayMorning)
            val viewModel = viewModel()
            viewModel.uiState.test {
                assertEquals(MomentFilter.ALL, (awaitState() as MomentListUiState.Content).filter)
                viewModel.onEvent(MomentListEvent.FilterSelected(MomentFilter.TO_DESCRIBE))
                val content = awaitItem() as MomentListUiState.Content
                assertEquals(MomentFilter.TO_DESCRIBE, content.filter)
                assertEquals(emptyList<MomentDay>(), content.days)
            }
        }

    @Test
    fun afterTheTherapyEnded_everyMomentOpensTheReadOnlyDetail() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = TestData.config.copy(therapyStatus = TherapyStatus.ENDED)
            moments.momentsFlow.value = listOf(mondayLater)
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(MomentListEvent.MomentClicked("m-3"))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(MomentListEffect.OpenDetail("m-3"), awaitItem())
            }
        }

    @Test
    fun click_opensDescribeForAMomentToDescribe_andDetailOtherwise() =
        runTest(mainDispatcherRule.testDispatcher) {
            moments.momentsFlow.value = listOf(mondayMorning, mondayLater)
            val viewModel = viewModel()
            viewModel.effect.test {
                viewModel.uiState.test {
                    awaitState()
                    viewModel.onEvent(MomentListEvent.FilterSelected(MomentFilter.ALL))
                    awaitItem()
                    viewModel.onEvent(MomentListEvent.MomentClicked("m-3"))
                    viewModel.onEvent(MomentListEvent.MomentClicked("m-2"))
                    viewModel.onEvent(MomentListEvent.MomentClicked("unknown"))
                    cancelAndIgnoreRemainingEvents()
                }
                assertEquals(MomentListEffect.OpenDescribe("m-3"), awaitItem())
                assertEquals(MomentListEffect.OpenDetail("m-2"), awaitItem())
                expectNoEvents()
            }
        }

    @Test
    fun noBaseline_showsTheLearningBanner_withTheConfiguredPeriod() =
        runTest(mainDispatcherRule.testDispatcher) {
            sensors.baselineFlow.value = null
            config.configFlow.value = TestData.config.copy(learningPeriodDays = 10)
            settings.settingsFlow.value = AppSettings(learningStartDate = today.minusDays(2))
            viewModel().uiState.test {
                assertEquals(MomentListUiState.Empty(LearningPeriod(days = 10)), awaitState())
                sensors.baselineFlow.value = baseline()
                assertEquals(MomentListUiState.Empty(learning = null), awaitItem())
            }
        }

    @Test
    fun learningPeriod_rules() {
        val learning = MomentListViewModel.Companion::learningPeriod
        // Not started yet (no sensor data): moments are manual, banner shown.
        assertEquals(LearningPeriod(7), learning(null, 7, false, today))
        // Last day of the period.
        assertEquals(LearningPeriod(7), learning(today.minusDays(6), 7, false, today))
        // Period over: no banner even without a baseline.
        assertNull(learning(today.minusDays(7), 7, false, today))
        // Baseline ready or no learning period configured.
        assertNull(learning(today, 7, true, today))
        assertNull(learning(null, 0, false, today))
    }

    @Test
    fun noConfigYet_usesTheDefaultPeriod() =
        runTest(mainDispatcherRule.testDispatcher) {
            sensors.baselineFlow.value = null
            config.configFlow.value = null
            viewModel().uiState.test {
                assertEquals(
                    MomentListUiState.Empty(LearningPeriod(MomentListViewModel.DEFAULT_LEARNING_DAYS)),
                    awaitState(),
                )
            }
        }

    private fun moment(
        id: String,
        startedAt: String,
        status: MomentStatus,
        description: String? = null,
        feelings: Set<String> = emptySet(),
        takeToSession: Boolean = false,
    ) = Moment(id, Instant.parse(startedAt), MomentSource.WATCH, status, description, feelings, takeToSession, null)

    private fun baseline() = Baseline(Instant.parse("2026-02-28T00:00:00Z"), 40.0, 5.0, 70.0, 4.0, 7)

    private suspend fun ReceiveTurbine<MomentListUiState>.awaitState(): MomentListUiState {
        var state = awaitItem()
        while (state == MomentListUiState.Loading) state = awaitItem()
        return state
    }
}
