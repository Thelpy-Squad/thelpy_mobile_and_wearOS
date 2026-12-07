package pl.thelpy.app.debug

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.R
import pl.thelpy.app.debug.model.InMemoryModelSettingsStore
import pl.thelpy.app.debug.model.ModelSettingsStore
import pl.thelpy.app.debug.model.ModelSwitches
import pl.thelpy.app.debug.model.PersonalOffset
import pl.thelpy.app.debug.model.PersonalOffsetSource
import pl.thelpy.app.debug.model.PersonalStatus
import pl.thelpy.app.debug.model.StoredPersonalFit
import pl.thelpy.app.debug.model.answeredRandomSurvey
import pl.thelpy.app.debug.model.modelVerdict
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.BaselineShortcut
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** T-028: the debug menu through the real app graph of the current flavor (mock or remote), in-memory Room. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class DebugMenuViewModelTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val mainDispatcherRule = MainDispatcherRule()

    @Inject lateinit var apiControls: DebugControls

    @Inject lateinit var sensorControls: DebugSensorControls

    @Inject lateinit var debugClock: DebugClock

    @Inject lateinit var appClock: Clock

    @Inject lateinit var sampleData: DebugSampleData

    @Inject lateinit var momentRepository: MomentRepository

    @Inject lateinit var ratingRepository: RatingRepository

    @Inject lateinit var notesRepository: NotesRepository

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var baselineShortcut: BaselineShortcut

    @Inject lateinit var arousalTest: ArousalTestRepository

    @Inject lateinit var database: ThelpyDatabase

    private val modelSettings = InMemoryModelSettingsStore()

    private val viewModel by lazy { viewModelWith(arousalTest, modelSettings) }

    private fun viewModelWith(
        arousal: ArousalTestRepository,
        settings: ModelSettingsStore,
        menuClock: DebugClock = debugClock,
    ): DebugMenuViewModel =
        DebugMenuViewModel(
            apiControls,
            sensorControls,
            menuClock,
            sampleData,
            momentRepository,
            sessionRepository,
            baselineShortcut,
            arousal,
            settings,
            PersonalOffsetSource(arousal, settings, menuClock),
        )

    /** Thursday 2026-03-05 12:00 Europe/Warsaw. */
    private val thursdayNoon = ZonedDateTime.of(2026, 3, 5, 12, 0, 0, 0, WARSAW_ZONE).toInstant()

    @Before
    fun setUp() {
        hiltRule.inject()
        debugClock.setTo(thursdayNoon)
    }

    private suspend fun content(): DebugMenuUiState.Content =
        viewModel.uiState.filterIsInstance<DebugMenuUiState.Content>().first()

    /** The menu once its pending confirmation is [expected] (`null`: nothing pending). */
    private suspend fun contentWithConfirmation(expected: DebugConfirmation?): DebugMenuUiState.Content =
        viewModel.uiState
            .filterIsInstance<DebugMenuUiState.Content>()
            .first { it.confirmation == expected }

    /** The "Dane z zegarka" section once [ready] holds for it (the first one is the loading section). */
    private suspend fun watchFiles(ready: (DebugWatchFilesSection) -> Boolean): DebugWatchFilesSection =
        viewModel.uiState
            .filterIsInstance<DebugMenuUiState.Content>()
            .mapNotNull { it.watchFiles }
            .first { ready(it) }

    @Test
    fun theAppClockIsTheDebugClock() {
        assertTrue(appClock is DebugClock)
        val drift = Duration.between(thursdayNoon, appClock.instant()).abs()
        assertTrue(drift < Duration.ofMinutes(1))
    }

    @Test
    fun flavorSectionsFollowTheFlavorControls() =
        runTest {
            val state = content()

            assertEquals(apiControls.available, state.api != null)
            assertEquals(sensorControls.available, state.sensors != null)
            assertTrue(state.clock.overridden)
            assertEquals(LocalDate.of(2026, 3, 5), state.clock.now.toLocalDate())
        }

    @Test
    fun apiSelectionsReachTheMockBackend() =
        runTest {
            val api = content().api ?: return@runTest // remote: nothing to switch

            viewModel.onEvent(DebugMenuEvent.SelectScenario("session-day"))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            viewModel.onEvent(DebugMenuEvent.SelectLatency(1_500L))
            viewModel.onEvent(DebugMenuEvent.SelectForcedError(ForcedError.OFFLINE))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)

            assertEquals("default", api.scenario)
            assertEquals(DebugApiSettings("session-day", 1_500L, ForcedError.OFFLINE), apiControls.settings.value)
            val updated =
                viewModel.uiState
                    .filterIsInstance<DebugMenuUiState.Content>()
                    .first { it.api?.scenario == "session-day" }
            assertEquals(ForcedError.OFFLINE, updated.api?.forcedError)
        }

    @Test
    fun clockShiftsJumpToSessionDayAndReset() =
        runTest {
            viewModel.onEvent(DebugMenuEvent.ShiftClock(Duration.ofDays(1)))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            assertEquals(LocalDate.of(2026, 3, 6), appClock.instant().atZone(WARSAW_ZONE).toLocalDate())

            // Friday → next Thursday 16:30.
            viewModel.onEvent(DebugMenuEvent.ClockToSessionDay)
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            val sessionDay = appClock.instant().atZone(WARSAW_ZONE)
            assertEquals(DayOfWeek.THURSDAY, sessionDay.dayOfWeek)
            assertEquals(LocalDate.of(2026, 3, 12), sessionDay.toLocalDate())
            assertEquals(LocalTime.of(16, 30), sessionDay.toLocalTime().truncatedTo(ChronoUnit.MINUTES))

            viewModel.onEvent(DebugMenuEvent.ResetClock)
            assertEquals(Duration.ZERO, debugClock.offset.value)
            assertFalse(content().clock.overridden)
        }

    @Test
    fun watchFilesSectionFollowsTheStoredFiles() =
        runTest {
            // Debug builds have the arousal test on (AppModule: BuildConfig.AROUSAL_TEST), so the section is there.
            assertTrue(arousalTest.enabled)
            val empty = watchFiles { it.totals != null }
            assertEquals(0, empty.totals?.count)
            assertTrue(empty.deliveries.isEmpty())
            assertEquals(LocalDate.of(2026, 3, 5), empty.today)

            database.rawWatchFileDao().insert(
                RawWatchFileEntity("watch-1", thursdayNoon, thursdayNoon, "node", 2_048L, "/no/watch-1"),
            )
            // Totals and the delivery list are two Room flows: wait until both saw the insert.
            val stored = watchFiles { it.totals?.count == 1 && it.deliveries.isNotEmpty() }
            assertEquals(2_048L, stored.totals?.bytes)
            assertEquals(thursdayNoon, stored.totals?.lastReceivedAt)
            val delivery = WatchDelivery(thursdayNoon, 1, thursdayNoon, thursdayNoon, 2_048L)
            assertEquals(delivery, stored.deliveries.single())
        }

    @Test
    fun watchFilesDatesFollowTheDebugClock() =
        runTest {
            assertEquals(LocalDate.of(2026, 3, 5), watchFiles { it.totals != null }.today)

            viewModel.onEvent(DebugMenuEvent.ShiftClock(Duration.ofDays(1)))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)

            assertEquals(LocalDate.of(2026, 3, 6), watchFiles { it.today == LocalDate.of(2026, 3, 6) }.today)
        }

    @Test
    fun simulateMomentAddsAWatchMomentNow() =
        runTest {
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.SimulateMoment)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                assertEquals(DebugMenuEffect.Message(R.string.debug_menu_moment_added), awaitItem())
            }

            val moment = momentRepository.moments.first().single()
            assertEquals(MomentSource.WATCH, moment.source)
            assertEquals(MomentStatus.TO_DESCRIBE, moment.status)
            assertTrue(Duration.between(thursdayNoon, moment.startedAt).abs() < Duration.ofMinutes(1))
        }

    @Test
    fun baselineFromRecentDataWithoutWatchDataSaysSo() =
        runTest {
            // D-084: the success path is covered in :core:data (BaselineShortcutTest).
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.BaselineFromRecentData)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                assertEquals(DebugMenuEffect.Message(R.string.debug_menu_baseline_not_enough), awaitItem())
            }
        }

    @Test
    fun seedFillsSpecSampleDataOnceAndClearErasesIt() =
        runTest {
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.SeedSampleData)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                assertEquals(DebugMenuEffect.Message(R.string.debug_menu_seeded), awaitItem())
                viewModel.onEvent(DebugMenuEvent.SeedSampleData)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                awaitItem()
            }

            // Thursday 2026-03-05 → Tuesday 03-03 and Wednesday 03-04 of the same week.
            val moments = momentRepository.moments.first().sortedBy { it.startedAt }
            assertEquals(
                listOf(
                    LocalDateTime.of(2026, 3, 3, 9, 12),
                    LocalDateTime.of(2026, 3, 3, 14, 32),
                    LocalDateTime.of(2026, 3, 4, 8, 47),
                ),
                moments.map { LocalDateTime.ofInstant(it.startedAt, WARSAW_ZONE) },
            )
            val (call, mother, undescribed) = moments
            assertEquals(MomentSource.WATCH, call.source)
            assertEquals("Telefon od szefa", call.description)
            assertEquals(setOf(Feelings.UNEASE, Feelings.ANGER), call.feelings)
            assertTrue(call.takeToSession)
            assertEquals(MomentSource.MANUAL, mother.source)
            assertEquals("Spotkanie z mamą", mother.description)
            assertEquals(MomentStatus.TO_DESCRIBE, undescribed.status)
            assertEquals(
                listOf(call.id),
                notesRepository.activeNote
                    .first()
                    ?.items
                    ?.map { it.momentId },
            )

            val ratings =
                ratingRepository.observeRatings(LocalDate.of(2026, 2, 27), LocalDate.of(2026, 3, 5)).first()
            assertEquals(
                mapOf(
                    LocalDate.of(2026, 2, 27) to 3,
                    LocalDate.of(2026, 2, 28) to 2,
                    LocalDate.of(2026, 3, 2) to 4,
                    LocalDate.of(2026, 3, 3) to 4,
                    LocalDate.of(2026, 3, 4) to 5,
                ),
                ratings.associate { it.date to it.face },
            )

            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.ClearData)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                assertEquals(DebugMenuEffect.Message(R.string.debug_menu_cleared), awaitItem())
            }
            assertEquals(emptyList<Any>(), momentRepository.moments.first())
            assertNull(notesRepository.activeNote.first())
        }

    @Test
    fun guardedActionsWaitForConfirmation() =
        runTest {
            val offset = debugClock.offset.value
            val guarded =
                listOf(
                    DebugMenuEvent.ClearData to DebugConfirmation.ClearData,
                    DebugMenuEvent.SimulateMoment to DebugConfirmation.SimulateMoment,
                    DebugMenuEvent.SeedSampleData to DebugConfirmation.SeedSampleData,
                    DebugMenuEvent.BaselineFromRecentData to DebugConfirmation.BaselineFromRecentData,
                    DebugMenuEvent.ShiftClock(Duration.ofDays(1)) to DebugConfirmation.ShiftClock(Duration.ofDays(1)),
                    DebugMenuEvent.ClockToSessionDay to DebugConfirmation.ClockToSessionDay,
                )
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                guarded.forEach { (request, expected) ->
                    viewModel.onEvent(request)
                    assertEquals(expected, contentWithConfirmation(expected).confirmation)
                    viewModel.onEvent(DebugMenuEvent.DismissPending)
                    contentWithConfirmation(null)
                }
                expectNoEvents()
            }
            assertEquals(offset, debugClock.offset.value)
            assertTrue(momentRepository.moments.first().isEmpty())
        }

    @Test
    fun cancelDoesNothing() =
        runTest {
            val offset = debugClock.offset.value
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.SimulateMoment)
                contentWithConfirmation(DebugConfirmation.SimulateMoment)
                viewModel.onEvent(DebugMenuEvent.DismissPending)
                contentWithConfirmation(null)

                viewModel.onEvent(DebugMenuEvent.ShiftClock(Duration.ofHours(1)))
                contentWithConfirmation(DebugConfirmation.ShiftClock(Duration.ofHours(1)))
                viewModel.onEvent(DebugMenuEvent.DismissPending)
                contentWithConfirmation(null)
                expectNoEvents()
            }
            assertTrue(momentRepository.moments.first().isEmpty())
            assertEquals(offset, debugClock.offset.value)
        }

    @Test
    fun cancelClearDataKeepsTheData() =
        runTest {
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.SimulateMoment)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                assertEquals(DebugMenuEffect.Message(R.string.debug_menu_moment_added), awaitItem())

                viewModel.onEvent(DebugMenuEvent.ClearData)
                contentWithConfirmation(DebugConfirmation.ClearData)
                viewModel.onEvent(DebugMenuEvent.DismissPending)
                contentWithConfirmation(null)
                expectNoEvents()
            }
            assertEquals(1, momentRepository.moments.first().size)
        }

    @Test
    fun confirmRunsTheAction() =
        runTest {
            val offset = debugClock.offset.value
            viewModel.effect.test(timeout = EFFECT_TIMEOUT) {
                viewModel.onEvent(DebugMenuEvent.ClearData)
                viewModel.onEvent(DebugMenuEvent.ConfirmPending)
                assertEquals(DebugMenuEffect.Message(R.string.debug_menu_cleared), awaitItem())
            }

            viewModel.onEvent(DebugMenuEvent.ShiftClock(Duration.ofHours(1)))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            assertEquals(offset.plus(Duration.ofHours(1)), debugClock.offset.value)
            contentWithConfirmation(null)
        }

    @Test
    fun safeChoicesNeedNoConfirmation() =
        runTest {
            viewModel.onEvent(DebugMenuEvent.ShiftClock(Duration.ofDays(1)))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            viewModel.onEvent(DebugMenuEvent.ResetClock)
            assertEquals(Duration.ZERO, debugClock.offset.value)
            contentWithConfirmation(null)

            if (!apiControls.available) return@runTest // remote: nothing to switch

            viewModel.onEvent(DebugMenuEvent.SelectForcedError(ForcedError.OFFLINE))
            contentWithConfirmation(DebugConfirmation.SelectForcedError(ForcedError.OFFLINE))
            assertEquals(ForcedError.NONE, apiControls.settings.value.forcedError)
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            assertEquals(ForcedError.OFFLINE, apiControls.settings.value.forcedError)
            viewModel.onEvent(DebugMenuEvent.SelectForcedError(ForcedError.NONE))
            assertEquals(ForcedError.NONE, apiControls.settings.value.forcedError)
            contentWithConfirmation(null)

            viewModel.onEvent(DebugMenuEvent.SelectScenario("session-day"))
            contentWithConfirmation(DebugConfirmation.SelectScenario("session-day"))
            assertEquals("default", apiControls.settings.value.scenario)
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)
            assertEquals("session-day", apiControls.settings.value.scenario)
            viewModel.onEvent(DebugMenuEvent.SelectScenario("default"))
            assertEquals("default", apiControls.settings.value.scenario)
            contentWithConfirmation(null)

            viewModel.onEvent(DebugMenuEvent.SelectLatency(1_500L))
            assertEquals(1_500L, apiControls.settings.value.latencyMs)
        }

    @Test
    fun playSensorScenarioWaitsForConfirmation() =
        runTest {
            if (!sensorControls.available) return@runTest // remote: the real watch
            val scenario = sensorControls.scenarios.first()

            viewModel.onEvent(DebugMenuEvent.PlaySensorScenario(scenario))
            contentWithConfirmation(DebugConfirmation.PlaySensorScenario(scenario))
            assertFalse(sensorControls.simulation.value is SensorSimulationState.Running)

            viewModel.onEvent(DebugMenuEvent.DismissPending)
            contentWithConfirmation(null)
        }

    /** The "Model" section once [ready] holds for it (the first one may be the loading section). */
    private suspend fun model(
        menu: DebugMenuViewModel = viewModel,
        ready: (DebugModelSection) -> Boolean,
    ): DebugModelSection =
        menu.uiState
            .filterIsInstance<DebugMenuUiState.Content>()
            .mapNotNull { it.model }
            .first { ready(it) }

    @Test
    fun modelSectionIsNullWhenTheArousalTestIsOff() =
        runTest {
            val off = viewModelWith(FakeArousalTestRepository(enabled = false), modelSettings)

            val state = off.uiState.filterIsInstance<DebugMenuUiState.Content>().first()
            assertNull(state.model)
            assertNull(state.watchFiles)
        }

    @Test
    fun modelSectionIsLoadingWhileTheVerdictsAreNotRead() =
        runTest {
            // A verdict window that never answers keeps the section in its loading state.
            val fake = FakeArousalTestRepository()
            val stalled =
                object : ArousalTestRepository by fake {
                    override fun observeVerdictsFrom(from: Instant): Flow<List<ModelVerdict>> =
                        flow<List<ModelVerdict>> { awaitCancellation() }
                }

            val loading = model(viewModelWith(stalled, modelSettings)) { true }
            assertNull(loading.stats)
            assertNull(loading.latest)
            assertEquals(LocalDate.of(2026, 3, 5), loading.today)
        }

    @Test
    fun aStoredVerdictUpdatesTheCounts() =
        runTest {
            val arousal = FakeArousalTestRepository()
            val menu = viewModelWith(arousal, modelSettings)

            arousal.verdicts.value = mapOf(thursdayNoon to modelVerdict(thursdayNoon, fired = true))
            val counted = model(menu) { it.stats?.verdictsToday == 1 }
            assertEquals(1, counted.stats?.firedSteps?.count)
            assertEquals(thursdayNoon, counted.latest?.t)

            // An off-wrist verdict is counted as off-wrist, never as scored.
            val offWrist = thursdayNoon.plusSeconds(30)
            arousal.verdicts.value = arousal.verdicts.value + (offWrist to modelVerdict(offWrist, onWrist = false))
            val updated = model(menu) { it.stats?.verdictsToday == 2 }
            assertEquals(1, updated.stats?.scoredSteps)
            assertEquals(1, updated.stats?.offWristSteps)
            assertEquals(offWrist, updated.latest?.t)
        }

    @Test
    fun personalSwitchStartsOffAndAppliesAtOnce() =
        runTest {
            assertFalse(modelSettings.switches.first().personal)

            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.PERSONAL, on = true))
            assertEquals(ModelSwitches(notifications = true, personal = true), modelSettings.switches.first())
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.PERSONAL, on = false))
            assertEquals(ModelSwitches(notifications = true), modelSettings.switches.first())
            contentWithConfirmation(null)
        }

    @Test
    fun theModelSectionCarriesThePersonalStatusWhateverTheSwitch() =
        runTest {
            val arousal = FakeArousalTestRepository()
            val survey = answeredRandomSurvey(index = 0, refAt = thursdayNoon.minusSeconds(HOUR_SECONDS))
            arousal.responses.value = mapOf(survey.id to survey)

            val section = model(viewModelWith(arousal, modelSettings)) { it.personal != null }

            assertFalse(section.switches.personal)
            assertEquals(PersonalStatus.Collecting(labelled = 1), section.personal)
        }

    @Test
    fun aStoredFitReachesTheModelSection() =
        runTest {
            val arousal = FakeArousalTestRepository()
            arousal.responses.value =
                (0 until PersonalOffset.N_SURVEYS).associate { index ->
                    val survey = answeredRandomSurvey(index, thursdayNoon.minus(Duration.ofHours(2L + index)))
                    survey.id to survey
                }
            val fitTime = thursdayNoon.minusSeconds(HOUR_SECONDS)
            val stored = StoredPersonalFit(offset = 0.184, fitTimeMs = fitTime.toEpochMilli(), used = 18)
            modelSettings.savePersonalFit(stored)

            val section = model(viewModelWith(arousal, modelSettings)) { it.personal != null }

            val labelled = PersonalOffset.N_SURVEYS
            val expected = PersonalStatus.Fitted(labelled, used = 18, offset = 0.184, fitTime = fitTime)
            assertEquals(expected, section.personal)
        }

    @Test
    fun modelDayFollowsTheDebugClock() =
        runTest {
            assertEquals(LocalDate.of(2026, 3, 5), model { it.stats != null }.today)

            viewModel.onEvent(DebugMenuEvent.ShiftClock(Duration.ofDays(1)))
            viewModel.onEvent(DebugMenuEvent.ConfirmPending)

            assertEquals(LocalDate.of(2026, 3, 6), model { it.today == LocalDate.of(2026, 3, 6) }.today)
        }

    @Test
    fun modelCountsReadTheDayBeforeSoTheyMatchAFullHistoryRun() =
        runTest {
            // Bursts from 22:15 on the previous day. At 25 min apart one starts at 22:40; at 20 min apart the cooldown
            // chain of the first bursts after midnight is in another phase than a run starting at 23:00 would be.
            val today = LocalDate.of(2026, 3, 5)
            for (spacingMinutes in listOf(25L, 20L)) {
                val history = burstHistory(spacingMinutes)
                val arousal = FakeArousalTestRepository()
                arousal.verdicts.value = history.associateBy { it.t }

                val menuStats = model(viewModelWith(arousal, modelSettings)) { it.stats != null }.stats
                assertEquals("every $spacingMinutes min", modelDayStats(history, today), menuStats)
            }
        }

    @Test
    fun aMenuLeftOpenOverTwoMidnightsRollsOverTwice() =
        runTest {
            val base = TestClock(LocalDateTime.of(2026, 3, 5, 23, 59, 30))
            val menu = viewModelWith(FakeArousalTestRepository(), modelSettings, DebugClock.forTest(base))
            backgroundScope.launch { menu.uiState.collect {} }
            assertEquals(LocalDate.of(2026, 3, 5), model(menu) { true }.today)

            moveBoth(base, Duration.ofSeconds(30))
            assertEquals(LocalDate.of(2026, 3, 6), model(menu) { it.today == LocalDate.of(2026, 3, 6) }.today)

            moveBoth(base, Duration.ofDays(1))
            assertEquals(LocalDate.of(2026, 3, 7), model(menu) { it.today == LocalDate.of(2026, 3, 7) }.today)
        }

    @Test
    fun aClockShiftReschedulesTheMidnightRollover() =
        runTest {
            val base = TestClock(LocalDateTime.of(2026, 3, 5, 12, 0))
            val menuClock = DebugClock.forTest(base)
            val menu = viewModelWith(FakeArousalTestRepository(), modelSettings, menuClock)
            backgroundScope.launch { menu.uiState.collect {} }
            assertEquals(LocalDate.of(2026, 3, 5), model(menu) { true }.today)

            // Shifted to 00:00 of the 6th: the next midnight is 24 h away, not the 12 h the old timer was set for.
            menuClock.shiftBy(Duration.ofHours(12))
            assertEquals(LocalDate.of(2026, 3, 6), model(menu) { it.today == LocalDate.of(2026, 3, 6) }.today)

            moveBoth(base, Duration.ofHours(24))
            assertEquals(LocalDate.of(2026, 3, 7), model(menu) { it.today == LocalDate.of(2026, 3, 7) }.today)
        }

    /** Moves the test clock and the virtual time together, so the menu's midnight waits fire at the same instant. */
    private fun TestScope.moveBoth(
        base: TestClock,
        by: Duration,
    ) {
        base.advanceBy(by)
        advanceTimeBy(by.toMillis())
        runCurrent()
    }

    @Test
    fun modelSwitchesApplyAtOnceWithoutConfirmation() =
        runTest {
            assertEquals(ModelSwitches(notifications = true), modelSettings.switches.first())

            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.NOTIFICATIONS, on = false))
            assertEquals(ModelSwitches(notifications = false), modelSettings.switches.first())
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.MUTE, on = false))
            assertEquals(ModelSwitches(notifications = false, mute = false), modelSettings.switches.first())
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.PERSISTENCE, on = false))
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.COOLDOWN, on = false))
            assertEquals(
                ModelSwitches(notifications = false, mute = false, persistence = false, cooldown = false),
                modelSettings.switches.first(),
            )
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.NOTIFICATIONS, on = true))
            assertEquals(
                ModelSwitches(notifications = true, mute = false, persistence = false, cooldown = false),
                modelSettings.switches.first(),
            )
            contentWithConfirmation(null)
        }

    @Test
    fun modelGateSwitchesStartOffAndApplyAtOnce() =
        runTest {
            val initial = modelSettings.switches.first()
            assertFalse(initial.dailyLimit)
            assertFalse(initial.surveyGap)

            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.DAILY_LIMIT, on = true))
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.SURVEY_GAP, on = true))
            assertEquals(
                ModelSwitches(notifications = true, dailyLimit = true, surveyGap = true),
                modelSettings.switches.first(),
            )
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.DAILY_LIMIT, on = false))
            assertEquals(
                ModelSwitches(notifications = true, surveyGap = true),
                modelSettings.switches.first(),
            )
            viewModel.onEvent(DebugMenuEvent.SetModelSwitch(ModelSwitch.SURVEY_GAP, on = false))
            assertEquals(ModelSwitches(notifications = true), modelSettings.switches.first())
            contentWithConfirmation(null)
        }
}

private val EFFECT_TIMEOUT = 10.seconds

private const val HOUR_SECONDS = 3_600L

/** Bursts of three fired steps, 30 s apart, every [spacingMinutes] from 22:15 on 2026-03-04 (Warsaw). */
private fun burstHistory(spacingMinutes: Long): List<ModelVerdict> {
    val firstBurst = ZonedDateTime.of(2026, 3, 4, 22, 15, 0, 0, WARSAW_ZONE).toInstant()
    return (0 until BURST_COUNT).flatMap { index ->
        val start = firstBurst.plus(Duration.ofMinutes(spacingMinutes * index))
        listOf(0L, 30L, 60L).map { modelVerdict(start.plusSeconds(it), fired = true) }
    }
}

private const val BURST_COUNT = 34
