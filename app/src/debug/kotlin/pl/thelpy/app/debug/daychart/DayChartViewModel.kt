package pl.thelpy.app.debug.daychart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import pl.thelpy.app.debug.ModelSignal
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ArousalTestRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** The chart's zoom: the full day, or a two-hour window of it. */
internal enum class ChartMode { FULL_DAY, ZOOM }

/** The marker the bottom sheet shows: a raw signal or a survey. */
internal sealed interface DayChartSelection {
    data class Signal(
        val signal: ModelSignal,
    ) : DayChartSelection

    data class Survey(
        val survey: SurveyMarker,
    ) : DayChartSelection
}

/** The screen's state: the day is still loading, or it is shown with its chart data. */
internal sealed interface DayChartUiState {
    data class Loading(
        val day: LocalDate,
        val isToday: Boolean,
    ) : DayChartUiState

    /** [windowStartMs] is the start of the zoom window (the default of the day when the user has not moved it). */
    data class Content(
        val data: DayChartData,
        val isToday: Boolean,
        val canGoNext: Boolean,
        val mode: ChartMode,
        val windowStartMs: Long,
        val selection: DayChartSelection?,
    ) : DayChartUiState
}

/** What the user can do on the chart. */
internal sealed interface DayChartEvent {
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

/** The day being loaded; [data] is `null` until its verdicts and survey rows are read. */
private data class LoadedDay(
    val day: LocalDate,
    val data: DayChartData?,
)

/**
 * "Wykres dnia" (debug menu, arousal field test): one Warsaw day of the watch model's verdicts and survey rows, in a
 * chart. Reads the arousal test's repository and the app clock; the day is today until the user moves it. Every write
 * is a debug-only view state: nothing leaves the phone.
 */
@HiltViewModel
internal class DayChartViewModel
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val clock: Clock,
        @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        private val settings = MutableStateFlow(ChartSettings(day = today()))

        /** The selected day with its data. Reloaded on every new verdict, so today refreshes live. */
        private val loaded: StateFlow<LoadedDay> =
            settings
                .map { it.day }
                .distinctUntilChanged()
                .flatMapLatest { selected ->
                    arousalTest
                        .observeLatestVerdict()
                        .mapLatest { LoadedDay(selected, loadDay(selected)) }
                        .onStart { emit(LoadedDay(selected, null)) }
                }.flowOn(defaultDispatcher)
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    LoadedDay(settings.value.day, null),
                )

        val uiState: StateFlow<DayChartUiState> =
            combine(loaded, settings) { loadedDay, chosen ->
                val isToday = chosen.day == today()
                // Content only for the chosen day: until its data is loaded the screen shows the loading state.
                val data = loadedDay.data?.takeIf { loadedDay.day == chosen.day }
                if (data == null) {
                    DayChartUiState.Loading(chosen.day, isToday)
                } else {
                    DayChartUiState.Content(
                        data = data,
                        isToday = isToday,
                        canGoNext = chosen.day < today(),
                        mode = chosen.mode,
                        windowStartMs = windowStartOf(data, chosen.window),
                        selection = chosen.selection,
                    )
                }
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                DayChartUiState.Loading(settings.value.day, settings.value.day == today()),
            )

        fun onEvent(event: DayChartEvent) {
            when (event) {
                DayChartEvent.PreviousDay -> {
                    changeDay(-1)
                }

                DayChartEvent.NextDay -> {
                    if (settings.value.day < today()) changeDay(1)
                }

                is DayChartEvent.SetMode -> {
                    settings.update {
                        it.copy(
                            mode = event.mode,
                            window =
                                if (event.mode ==
                                    ChartMode.ZOOM
                                ) {
                                    null
                                } else {
                                    it.window
                                },
                        )
                    }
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
            val signal = currentData()?.signals?.firstOrNull { it.t == t } ?: return
            settings.update { it.copy(selection = DayChartSelection.Signal(signal)) }
        }

        private fun selectSurvey(id: String) {
            val survey = currentData()?.surveys?.firstOrNull { it.id == id } ?: return
            settings.update { it.copy(selection = DayChartSelection.Survey(survey)) }
        }

        /** The loaded data of the chosen day, or `null` while it loads. */
        private fun currentData(): DayChartData? {
            val loadedDay = loaded.value
            return loadedDay.data?.takeIf { loadedDay.day == settings.value.day }
        }

        private suspend fun loadDay(selected: LocalDate): DayChartData {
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

        private fun today(): LocalDate = clock.today()

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L

            /** The verdicts before the day, so the filters and the cooldown see the MODEL decision's history. */
            val LOOKBACK: Duration = Duration.ofHours(24)

            /** The verdicts after the day's end: the last step of the day lies before it, the hour after is margin. */
            val AFTER_DAY: Duration = Duration.ofHours(1)
        }
    }
