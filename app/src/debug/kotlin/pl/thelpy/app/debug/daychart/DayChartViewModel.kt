package pl.thelpy.app.debug.daychart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import pl.thelpy.app.debug.ModelSignal
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ArousalTestRepository
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** The chart's zoom: the full day, or a two-hour window of it. */
internal enum class ChartMode { FULL_DAY, ZOOM }

/**
 * The marker the bottom sheet shows, by its key: the signal's time or the survey's id. The state looks the marker up in
 * the current data on every change, so a refreshed signal shows its new flags, and a marker that is gone shows nothing.
 */
internal sealed interface DayChartSelection {
    data class Signal(
        val t: Instant,
    ) : DayChartSelection

    data class Survey(
        val id: String,
    ) : DayChartSelection
}

/** The screen's state: the day is still loading, it failed to load, or it is shown with its chart data. */
internal sealed interface DayChartUiState {
    data class Loading(
        val day: LocalDate,
        val isToday: Boolean,
    ) : DayChartUiState

    /** The day could not be read; the picker still moves to the other days. */
    data class Error(
        val day: LocalDate,
        val isToday: Boolean,
        val canGoNext: Boolean,
    ) : DayChartUiState

    /**
     * [windowStartMs] is the start of the zoom window (the default of the day when the user has not moved it). The
     * selected marker is in [selectedSignal] or [selectedSurvey]; both are `null` without a selection, or when the
     * marker is gone.
     */
    data class Content(
        val data: DayChartData,
        val isToday: Boolean,
        val canGoNext: Boolean,
        val mode: ChartMode,
        val windowStartMs: Long,
        val selectedSignal: ModelSignal?,
        val selectedSurvey: SurveyMarker?,
    ) : DayChartUiState
}

/** What the user can do on the chart. */
internal sealed interface DayChartEvent {
    /** The screen was opened: it starts again on today, the full day, without a selection. */
    data object Opened : DayChartEvent

    data object PreviousDay : DayChartEvent

    data object NextDay : DayChartEvent

    data class SetMode(
        val mode: ChartMode,
    ) : DayChartEvent

    data class ShiftWindow(
        val byMs: Long,
    ) : DayChartEvent

    data class PanWindow(
        val toStartMs: Long,
    ) : DayChartEvent

    data class ZoomAt(
        val tMs: Long,
    ) : DayChartEvent

    data class SelectSignal(
        val t: Instant,
    ) : DayChartEvent

    data class SelectSurvey(
        val id: String,
    ) : DayChartEvent

    data object DismissSelection : DayChartEvent
}

/**
 * What the user has chosen. One flow, so every action is one emission: the zoom and its window never show half-changed.
 * [window] is the zoom window's start chosen by the user; `null` = the default of the day.
 */
private data class ChartSettings(
    val day: LocalDate,
    val mode: ChartMode = ChartMode.FULL_DAY,
    val window: Long? = null,
    val selection: DayChartSelection? = null,
)

/** What a load of a day gave: nothing yet, its data, or a failure. */
private sealed interface DayLoad {
    data object Loading : DayLoad

    data class Ready(
        val data: DayChartData,
    ) : DayLoad

    data object Failed : DayLoad
}

/** The day a load is for, with what it gave. */
private data class LoadedDay(
    val day: LocalDate,
    val load: DayLoad,
)

/**
 * "Wykres dnia" (debug menu, arousal field test): one Warsaw day of the watch model's verdicts and survey rows, in a
 * chart. Reads the arousal test's repository and the app clock; the day is today until the user moves it. Every write
 * is a debug-only view state: nothing leaves the phone.
 */
@Suppress("TooManyFunctions") // One function per event of the screen and per value the chart derives from them.
@HiltViewModel
internal class DayChartViewModel
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val clock: Clock,
        @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        private val settings = MutableStateFlow(ChartSettings(day = today()))

        /**
         * The selected day with its data. Reloaded on every new verdict and every minute, so today refreshes live: the
         * trailing gap grows and the day changes at midnight without a new verdict.
         */
        private val loaded: StateFlow<LoadedDay> =
            settings
                .map { it.day }
                .distinctUntilChanged()
                .flatMapLatest { selected ->
                    merge(arousalTest.observeLatestVerdict().map { Unit }, minuteTicks())
                        .mapLatest { LoadedDay(selected, loadDay(selected)) }
                        .onStart { emit(LoadedDay(selected, DayLoad.Loading)) }
                }.flowOn(defaultDispatcher)
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    LoadedDay(settings.value.day, DayLoad.Loading),
                )

        val uiState: StateFlow<DayChartUiState> =
            combine(loaded, settings) { loadedDay, chosen ->
                val isToday = chosen.day == today()
                val canGoNext = chosen.day < today()
                // A load of another day than the chosen one is stale: the screen shows the loading state until its own.
                val load = loadedDay.load.takeIf { loadedDay.day == chosen.day }
                when (load) {
                    is DayLoad.Ready -> content(chosen, load.data, isToday, canGoNext)
                    DayLoad.Failed -> DayChartUiState.Error(chosen.day, isToday, canGoNext)
                    DayLoad.Loading, null -> DayChartUiState.Loading(chosen.day, isToday)
                }
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                DayChartUiState.Loading(settings.value.day, settings.value.day == today()),
            )

        fun onEvent(event: DayChartEvent) {
            when (event) {
                DayChartEvent.Opened -> {
                    settings.update { ChartSettings(day = today()) }
                }

                DayChartEvent.PreviousDay -> {
                    changeDay(-1)
                }

                DayChartEvent.NextDay -> {
                    if (settings.value.day < today()) changeDay(1)
                }

                is DayChartEvent.SetMode -> {
                    setMode(event.mode)
                }

                is DayChartEvent.ShiftWindow -> {
                    currentData()?.let { data ->
                        settings.update {
                            it.copy(
                                window = clampWindowStart(windowStartOf(data, it.window) + event.byMs, data),
                            )
                        }
                    }
                }

                is DayChartEvent.PanWindow -> {
                    currentData()?.let { data ->
                        settings.update { it.copy(window = clampWindowStart(event.toStartMs, data)) }
                    }
                }

                is DayChartEvent.ZoomAt -> {
                    zoomAt(event.tMs)
                }

                is DayChartEvent.SelectSignal -> {
                    selectSignal(event.t)
                }

                is DayChartEvent.SelectSurvey -> {
                    selectSurvey(event.id)
                }

                DayChartEvent.DismissSelection -> {
                    settings.update { it.copy(selection = null) }
                }
            }
        }

        private fun content(
            chosen: ChartSettings,
            data: DayChartData,
            isToday: Boolean,
            canGoNext: Boolean,
        ): DayChartUiState.Content {
            val selection = chosen.selection
            return DayChartUiState.Content(
                data = data,
                isToday = isToday,
                canGoNext = canGoNext,
                mode = chosen.mode,
                windowStartMs = windowStartOf(data, chosen.window),
                selectedSignal =
                    (selection as? DayChartSelection.Signal)?.let { key ->
                        data.signals.firstOrNull { it.t == key.t }
                    },
                selectedSurvey =
                    (selection as? DayChartSelection.Survey)?.let { key ->
                        data.surveys.firstOrNull { it.id == key.id }
                    },
            )
        }

        /**
         * A change of mode resets the window: a zoom starts at its default. Choosing the mode that is shown keeps the
         * window, so a panned zoom stays where it is.
         */
        private fun setMode(mode: ChartMode) {
            settings.update { current ->
                when {
                    current.mode == mode -> current
                    mode == ChartMode.ZOOM -> current.copy(mode = mode, window = null)
                    else -> current.copy(mode = mode)
                }
            }
        }

        /** Moves the chosen day by [days]; the mode is kept, the window and the selection are reset. */
        private fun changeDay(days: Long) {
            settings.update { it.copy(day = it.day.plusDays(days), window = null, selection = null) }
        }

        /** Tap on the full-day chart: zoom to two hours centred on [tMs]. */
        private fun zoomAt(tMs: Long) {
            val data = currentData() ?: return
            settings.update {
                it.copy(
                    mode = ChartMode.ZOOM,
                    window = clampWindowStart(tMs - ZOOM_WINDOW_MS / 2, data),
                )
            }
        }

        private fun selectSignal(t: Instant) {
            val data = currentData() ?: return
            if (data.signals.any { it.t == t }) {
                settings.update { it.copy(selection = DayChartSelection.Signal(t)) }
            }
        }

        private fun selectSurvey(id: String) {
            val data = currentData() ?: return
            if (data.surveys.any { it.id == id }) {
                settings.update { it.copy(selection = DayChartSelection.Survey(id)) }
            }
        }

        /** The loaded data of the chosen day, or `null` while it loads or failed. */
        private fun currentData(): DayChartData? {
            val loadedDay = loaded.value
            val ready = loadedDay.load as? DayLoad.Ready ?: return null
            return ready.data.takeIf { loadedDay.day == settings.value.day }
        }

        /**
         * The day's chart, or [DayLoad.Failed]: any failure of the repository shows the error state; the cause is not
         * shown. Cancellation is not a failure.
         */
        @Suppress("TooGenericExceptionCaught") // The repository may fail in any way; the screen shows its error text.
        private suspend fun loadDay(selected: LocalDate): DayLoad =
            try {
                DayLoad.Ready(readDay(selected))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                Timber.w("day chart: the day failed to load (%s)", failure.javaClass.simpleName)
                DayLoad.Failed
            }

        private suspend fun readDay(selected: LocalDate): DayChartData {
            val start = selected.atStartOfDay(WARSAW_ZONE).toInstant()
            val end = selected.plusDays(1).atStartOfDay(WARSAW_ZONE).toInstant()
            val verdicts = arousalTest.verdictsBetween(start.minus(LOOKBACK), end.plus(AFTER_DAY))
            return assembleDayChart(selected, verdicts, arousalTest.allResponses(), now = clock.instant())
        }

        /** The window start: the user's choice clamped to the day, or the default of the day. */
        private fun windowStartOf(
            data: DayChartData,
            chosen: Long?,
        ): Long = if (chosen != null) clampWindowStart(chosen, data) else defaultWindowStart(data)

        /**
         * Today: the window ends now. Another day: it starts at the hour of its first verdict (the start of the day
         * without verdicts). Both are clamped into the day.
         */
        private fun defaultWindowStart(data: DayChartData): Long {
            if (data.day == today()) return clampWindowStart(clock.instant().toEpochMilli() - ZOOM_WINDOW_MS, data)
            val firstPoint = data.points.firstOrNull()
            val firstHour =
                firstPoint?.let {
                    Instant
                        .ofEpochMilli(
                            it.tMs,
                        ).truncatedTo(ChronoUnit.HOURS)
                        .toEpochMilli()
                }
            return clampWindowStart(firstHour ?: data.startMs, data)
        }

        /** One emission now and then one every minute: the trailing gap and today move without any new verdict. */
        private fun minuteTicks(): Flow<Unit> =
            flow {
                while (true) {
                    emit(Unit)
                    delay(MINUTE_MS)
                }
            }

        private fun today(): LocalDate = clock.today()

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val MINUTE_MS = 60_000L

            /** The verdicts before the day, so the filters and the cooldown see the MODEL decision's history. */
            val LOOKBACK: Duration = Duration.ofHours(24)

            /** The verdicts after the day's end: the last step of the day lies before it, the hour after is margin. */
            val AFTER_DAY: Duration = Duration.ofHours(1)
        }
    }
