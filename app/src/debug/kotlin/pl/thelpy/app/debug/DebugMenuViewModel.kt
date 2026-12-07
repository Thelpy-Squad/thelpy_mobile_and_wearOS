package pl.thelpy.app.debug

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import pl.thelpy.app.R
import pl.thelpy.app.debug.model.ModelPromptEvaluator
import pl.thelpy.app.debug.model.ModelSettingsStore
import pl.thelpy.app.debug.model.ModelSwitches
import pl.thelpy.app.debug.model.PersonalOffsetSource
import pl.thelpy.app.debug.model.PersonalStatus
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.nowInWarsaw
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.BaselineShortcut
import pl.thelpy.core.data.repository.BaselineShortcutResult
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.RawWatchFileTotals
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/** Mock backend section; `null` in the remote flavor (nothing to switch). */
internal data class DebugApiSection(
    val scenarios: List<String>,
    val scenario: String,
    val latencyOptionsMs: List<Long>,
    val latencyMs: Long,
    val forcedError: ForcedError,
)

/** Simulated watch section; `null` in the remote flavor (real watch). */
internal data class DebugSensorSection(
    val scenarios: List<String>,
    val simulation: SensorSimulationState,
    val watchConnected: Boolean,
)

/** App clock: "now" as the app sees it (Europe/Warsaw) and whether it is overridden. */
internal data class DebugClockSection(
    val now: LocalDateTime,
    val overridden: Boolean,
)

/**
 * "Dane z zegarka" (arousal test): totals of the stored raw watch files and their recent deliveries. [totals] is `null`
 * until the first rows are read, when the section shows that it is loading. [today] is the app's date, for the date
 * prefix of the times.
 */
internal data class DebugWatchFilesSection(
    val totals: RawWatchFileTotals?,
    val deliveries: List<WatchDelivery>,
    val today: LocalDate,
)

/**
 * "Model" (arousal test): switches, today's counts, the newest verdict and the per-person offset's status. [stats] and
 * [personal] are null while loading.
 */
internal data class DebugModelSection(
    val switches: ModelSwitches,
    val stats: ModelDayStats?,
    val latest: ModelVerdict?,
    val today: LocalDate,
    val personal: PersonalStatus? = null,
)

/** The "Model" switches of the debug menu, one per [ModelSwitches] field. */
internal enum class ModelSwitch { NOTIFICATIONS, MUTE, PERSISTENCE, COOLDOWN, DAILY_LIMIT, SURVEY_GAP, PERSONAL }

internal sealed interface DebugMenuUiState {
    data object Loading : DebugMenuUiState

    data class Content(
        val api: DebugApiSection?,
        val sensors: DebugSensorSection?,
        val clock: DebugClockSection,
        val busy: Boolean,
        /** `null` when the arousal test is off. */
        val watchFiles: DebugWatchFilesSection?,
        /** `null` when the arousal test is off. */
        val model: DebugModelSection? = null,
        /** The action waiting for the tester's confirmation, `null` when none (see [DebugConfirmation]). */
        val confirmation: DebugConfirmation? = null,
    ) : DebugMenuUiState
}

internal sealed interface DebugMenuEvent {
    data class SelectScenario(
        val scenario: String,
    ) : DebugMenuEvent

    data class SelectLatency(
        val latencyMs: Long,
    ) : DebugMenuEvent

    data class SelectForcedError(
        val error: ForcedError,
    ) : DebugMenuEvent

    data class PlaySensorScenario(
        val scenario: String,
    ) : DebugMenuEvent

    data object StopSensorScenario : DebugMenuEvent

    data class SetWatchConnected(
        val connected: Boolean,
    ) : DebugMenuEvent

    data class ShiftClock(
        val by: Duration,
    ) : DebugMenuEvent

    /** Thursday (session day) 16:30, just before the persona's session. */
    data object ClockToSessionDay : DebugMenuEvent

    data object ResetClock : DebugMenuEvent

    data object SimulateMoment : DebugMenuEvent

    data object SeedSampleData : DebugMenuEvent

    /** Baseline from the last 24 h of watch data, learning period ended (D-084): the moment chart shows at once. */
    data object BaselineFromRecentData : DebugMenuEvent

    data object ClearData : DebugMenuEvent

    /** The tester confirmed the action waiting in [DebugMenuUiState.Content.confirmation]. */
    data object ConfirmPending : DebugMenuEvent

    /** The tester cancelled the action waiting for confirmation. */
    data object DismissPending : DebugMenuEvent

    /** A "Model" switch was flipped. Applied at once: the switches only decide when a model notification comes. */
    data class SetModelSwitch(
        val switch: ModelSwitch,
        val on: Boolean,
    ) : DebugMenuEvent
}

internal sealed interface DebugMenuEffect {
    data class Message(
        @param:StringRes val text: Int,
    ) : DebugMenuEffect
}

/**
 * Debug menu (T-028, SPEC §9.1). Talks to flavor code only through [DebugControls] and [DebugSensorControls]; local
 * data goes through the `:core:data` repositories, so "Symuluj moment" and the seed behave like real app data.
 * Actions that write data or change app behaviour wait in [pending] until the tester confirms them; the safe choices
 * (going back to the default, no forced error, resetting the clock) apply at once.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "LongParameterList") // One handler and one dependency per debug action.
internal class DebugMenuViewModel
    @Inject
    constructor(
        private val apiControls: DebugControls,
        private val sensorControls: DebugSensorControls,
        private val clock: DebugClock,
        private val sampleData: DebugSampleData,
        private val momentRepository: MomentRepository,
        private val sessionRepository: SessionRepository,
        private val baselineShortcut: BaselineShortcut,
        private val arousalTest: ArousalTestRepository,
        private val modelSettings: ModelSettingsStore,
        private val personalOffset: PersonalOffsetSource,
    ) : ViewModel() {
        private val busy = MutableStateFlow(false)
        private val pending = MutableStateFlow<DebugConfirmation?>(null)
        private val effects = Channel<DebugMenuEffect>(Channel.BUFFERED)

        val effect: Flow<DebugMenuEffect> = effects.receiveAsFlow()

        private val content: Flow<DebugMenuUiState.Content> =
            combine(
                apiControls.settings,
                sensorControls.simulation,
                sensorControls.watchConnected,
                clock.offset,
                busy,
            ) { api, simulation, connected, offset, isBusy ->
                DebugMenuUiState.Content(
                    api =
                        if (apiControls.available) {
                            DebugApiSection(
                                scenarios = apiControls.scenarios,
                                scenario = api.scenario,
                                latencyOptionsMs = apiControls.latencyOptionsMs,
                                latencyMs = api.latencyMs,
                                forcedError = api.forcedError,
                            )
                        } else {
                            null
                        },
                    sensors =
                        if (sensorControls.available) {
                            DebugSensorSection(sensorControls.scenarios, simulation, connected)
                        } else {
                            null
                        },
                    clock = DebugClockSection(clock.nowInWarsaw().toLocalDateTime(), overridden = !offset.isZero),
                    busy = isBusy,
                    watchFiles = null,
                    model = null,
                )
            }

        /**
         * Emits now, at every Warsaw midnight while the menu is open (so the date prefixes roll over), and again when
         * the debug clock moves. A move restarts the wait, so the delay to midnight is computed from the shifted clock.
         * Each wait is one delay to the next midnight, not a periodic timer, so the scheduler stays idle between.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        private val midnight: Flow<Unit> =
            clock.offset.transformLatest {
                emit(Unit)
                while (true) {
                    val now = clock.nowInWarsaw()
                    val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(WARSAW_ZONE)
                    delay(Duration.between(now, nextMidnight).toMillis())
                    emit(Unit)
                }
            }

        /**
         * The "Dane z zegarka" section, or `null` when the arousal test is off. It starts as a loading section until
         * the first rows are read, so the menu never waits for the database. Emits again on every store or delete,
         * when the debug clock moves, and at midnight.
         */
        private val watchFiles: Flow<DebugWatchFilesSection?> =
            if (arousalTest.enabled) {
                combine(
                    arousalTest.observeRawFileTotals(),
                    arousalTest.observeLatestRawFiles(LATEST_FILES_LIMIT),
                    clock.offset,
                    midnight,
                ) { totals, files, _, _ ->
                    DebugWatchFilesSection(
                        totals = totals,
                        deliveries = groupDeliveries(files, truncated = files.size >= LATEST_FILES_LIMIT),
                        today = clock.nowInWarsaw().toLocalDate(),
                    )
                }.onStart<DebugWatchFilesSection?> { emit(loadingWatchFiles()) }
            } else {
                flowOf(null)
            }

        /**
         * The "Model" section, or `null` when the arousal test is off. It starts as a loading section until the
         * verdicts are read, so the menu shows at once. Emits again on every stored verdict, on a switch change, when
         * the debug clock moves, and at midnight. The personal offset's status is read with each emission.
         */
        private val model: Flow<DebugModelSection?> =
            if (arousalTest.enabled) {
                combine(
                    modelSettings.switches,
                    arousalTest.observeLatestVerdict(),
                    modelWindow(),
                ) { switches, latest, (today, verdicts) ->
                    DebugModelSection(
                        switches = switches,
                        stats = modelDayStats(verdicts, today),
                        latest = latest,
                        today = today,
                        personal = personalOffset.status(),
                    )
                }.onStart<DebugModelSection?> { emit(loadingModel()) }
            } else {
                flowOf(null)
            }

        /**
         * Today's date with the verdicts from [MODEL_WINDOW_BEFORE_DAY] before its start on. The window moves at
         * midnight and when the debug clock moves; the day before lets the filters and the cooldown chain see the same
         * history as the MODEL decision, so the counts match a run over the full history.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        private fun modelWindow(): Flow<Pair<LocalDate, List<ModelVerdict>>> =
            combine(clock.offset, midnight) { _, _ -> clock.nowInWarsaw().toLocalDate() }
                .flatMapLatest { today ->
                    val from = today.atStartOfDay(WARSAW_ZONE).toInstant().minus(MODEL_WINDOW_BEFORE_DAY)
                    arousalTest.observeVerdictsFrom(from).map { today to it }
                }

        val uiState: StateFlow<DebugMenuUiState> =
            combine(content, watchFiles, model, pending) { state, files, modelSection, confirmation ->
                state.copy(watchFiles = files, model = modelSection, confirmation = confirmation)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DebugMenuUiState.Loading)

        @Suppress("CyclomaticComplexMethod") // One branch per event; each branch is a single call.
        fun onEvent(event: DebugMenuEvent) {
            when (event) {
                is DebugMenuEvent.SelectScenario -> selectScenario(event.scenario)
                is DebugMenuEvent.SelectLatency -> apiControls.setLatency(event.latencyMs)
                is DebugMenuEvent.SelectForcedError -> selectForcedError(event.error)
                is DebugMenuEvent.PlaySensorScenario -> ask(DebugConfirmation.PlaySensorScenario(event.scenario))
                DebugMenuEvent.StopSensorScenario -> sensorControls.stop()
                is DebugMenuEvent.SetWatchConnected -> sensorControls.setWatchConnected(event.connected)
                is DebugMenuEvent.ShiftClock -> ask(DebugConfirmation.ShiftClock(event.by))
                DebugMenuEvent.ClockToSessionDay -> ask(DebugConfirmation.ClockToSessionDay)
                DebugMenuEvent.ResetClock -> clock.reset()
                DebugMenuEvent.SimulateMoment -> askForData(DebugConfirmation.SimulateMoment)
                DebugMenuEvent.SeedSampleData -> askForData(DebugConfirmation.SeedSampleData)
                DebugMenuEvent.BaselineFromRecentData -> askForData(DebugConfirmation.BaselineFromRecentData)
                DebugMenuEvent.ClearData -> askForData(DebugConfirmation.ClearData)
                DebugMenuEvent.ConfirmPending -> confirmPending()
                DebugMenuEvent.DismissPending -> pending.value = null
                is DebugMenuEvent.SetModelSwitch -> setModelSwitch(event.switch, event.on)
            }
        }

        /** Applied at once and without confirmation: the switches only decide what triggers a model notification. */
        private fun setModelSwitch(
            switch: ModelSwitch,
            on: Boolean,
        ) {
            viewModelScope.launch {
                modelSettings.update { current ->
                    when (switch) {
                        ModelSwitch.NOTIFICATIONS -> current.copy(notifications = on)
                        ModelSwitch.MUTE -> current.copy(mute = on)
                        ModelSwitch.PERSISTENCE -> current.copy(persistence = on)
                        ModelSwitch.COOLDOWN -> current.copy(cooldown = on)
                        ModelSwitch.DAILY_LIMIT -> current.copy(dailyLimit = on)
                        ModelSwitch.SURVEY_GAP -> current.copy(surveyGap = on)
                        ModelSwitch.PERSONAL -> current.copy(personal = on)
                    }
                }
            }
        }

        /** Going back to the default scenario is safe, like resetting the clock; other changes wait for the tester. */
        private fun selectScenario(scenario: String) {
            val current = apiControls.settings.value.scenario
            when {
                scenario == current -> Unit
                scenario == DEFAULT_SCENARIO -> apiControls.setScenario(scenario)
                else -> ask(DebugConfirmation.SelectScenario(scenario))
            }
        }

        /** Switching the forced error off is safe; forcing one waits for the tester. */
        private fun selectForcedError(error: ForcedError) {
            val current = apiControls.settings.value.forcedError
            when {
                error == current -> Unit
                error == ForcedError.NONE -> apiControls.setForcedError(error)
                else -> ask(DebugConfirmation.SelectForcedError(error))
            }
        }

        /** Nothing runs until [DebugMenuEvent.ConfirmPending]; a new request replaces the pending one. */
        private fun ask(confirmation: DebugConfirmation) {
            pending.value = confirmation
        }

        /** Data actions also wait for an earlier one that is still running. */
        private fun askForData(confirmation: DebugConfirmation) {
            if (!busy.value) ask(confirmation)
        }

        /** A data action confirmed while another one still runs stays pending: the tester can confirm again later. */
        private fun confirmPending() {
            val confirmation = pending.value
            if (confirmation == null) return
            if (confirmation.usesData && busy.value) return
            pending.value = null
            perform(confirmation)
        }

        /** Runs the action behind [confirmation]: the code that ran straight from the menu before confirmations. */
        private fun perform(confirmation: DebugConfirmation) {
            when (confirmation) {
                is DebugConfirmation.ShiftClock -> {
                    clock.shiftBy(confirmation.by)
                }

                DebugConfirmation.ClockToSessionDay -> {
                    clock.setTo(nextSessionDay())
                }

                DebugConfirmation.SimulateMoment -> {
                    simulateMoment()
                }

                DebugConfirmation.SeedSampleData -> {
                    runBusy(R.string.debug_menu_seeded) { sampleData.seed() }
                }

                DebugConfirmation.BaselineFromRecentData -> {
                    baselineFromRecentData()
                }

                DebugConfirmation.ClearData -> {
                    runBusy(R.string.debug_menu_cleared) { sessionRepository.deleteLocalData() }
                }

                is DebugConfirmation.SelectScenario -> {
                    apiControls.setScenario(confirmation.scenario)
                }

                is DebugConfirmation.SelectForcedError -> {
                    apiControls.setForcedError(confirmation.error)
                }

                is DebugConfirmation.PlaySensorScenario -> {
                    sensorControls.play(confirmation.scenario)
                }
            }
        }

        /** A WATCH moment starting now, as if the detector had found one (no notification yet, T-063). */
        private fun simulateMoment() {
            runBusy(R.string.debug_menu_moment_added) {
                momentRepository.record(MomentSource.WATCH, clock.instant(), detectorVersion = SIMULATED_DETECTOR)
            }
        }

        private fun baselineFromRecentData() {
            runBusy {
                when (baselineShortcut.fromRecentData()) {
                    is BaselineShortcutResult.Computed -> R.string.debug_menu_baseline_set
                    BaselineShortcutResult.NotEnoughData -> R.string.debug_menu_baseline_not_enough
                }
            }
        }

        private fun runBusy(
            @StringRes done: Int,
            block: suspend () -> Unit,
        ) {
            runBusy {
                block()
                done
            }
        }

        /** Runs [block] with the menu disabled and shows the message it returns. */
        private fun runBusy(block: suspend () -> Int) {
            viewModelScope.launch {
                busy.value = true
                try {
                    effects.send(DebugMenuEffect.Message(block()))
                } finally {
                    busy.value = false
                }
            }
        }

        /** The section while the first rows are read: no totals yet, today's date. */
        private fun loadingWatchFiles(): DebugWatchFilesSection =
            DebugWatchFilesSection(totals = null, deliveries = emptyList(), today = clock.nowInWarsaw().toLocalDate())

        /**
         * The "Model" section while the verdicts are read: no counts yet, and the default switches until the stored
         * ones arrive. Not awaited from the store: the menu's first content must not wait for a disk read.
         */
        private fun loadingModel(): DebugModelSection =
            DebugModelSection(
                switches = ModelSwitches(),
                stats = null,
                latest = null,
                today = clock.nowInWarsaw().toLocalDate(),
            )

        /** Next Thursday (or today when it is Thursday before then) at 16:30 Europe/Warsaw. */
        private fun nextSessionDay(): Instant {
            val now = clock.nowInWarsaw()
            var date = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY))
            if (date == now.toLocalDate() && !now.toLocalTime().isBefore(SESSION_DAY_TIME)) date = date.plusWeeks(1)
            return date.atTime(SESSION_DAY_TIME).atZone(WARSAW_ZONE).toInstant()
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val SIMULATED_DETECTOR = "debug-menu"
            const val DEFAULT_SCENARIO = "default"
            val SESSION_DAY_TIME: LocalTime = LocalTime.of(16, 30)

            /** The "Model" counts start a day before: the same lookback as the MODEL decision (its cooldown chain). */
            val MODEL_WINDOW_BEFORE_DAY: Duration = ModelPromptEvaluator.LOOKBACK
        }
    }
