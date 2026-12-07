package pl.thelpy.app.debug

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import pl.thelpy.app.R
import pl.thelpy.app.debug.catalog.CatalogRow
import pl.thelpy.app.debug.model.ModelSwitches
import pl.thelpy.app.debug.model.PersonalStatus
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.RawWatchFileTotals
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/** Scroll container of the debug menu (tests scroll to nodes in it). */
internal const val DEBUG_MENU_LIST_TAG = "debug_menu_list"

/** Debug menu wired to [DebugMenuViewModel]; messages from the view model appear as snackbars. */
@Composable
internal fun DebugMenuRoute(
    viewModel: DebugMenuViewModel,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDayChart: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is DebugMenuEffect.Message -> snackbarHostState.showSnackbar(resources.getString(effect.text))
            }
        }
    }
    DebugMenuScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onOpenCatalog = onOpenCatalog,
        onOpenDayChart = onOpenDayChart,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
    )
}

/**
 * Debug menu (T-028, SPEC §9.1): mock backend (scenario, latency, forced error), simulated watch (sensor scenario,
 * connection), app clock override, local data ("Symuluj moment", sample data, "Wyczyść dane") and the component
 * catalog (T-017). Flavor-specific sections are hidden when the flavor has nothing to control (remote).
 */
@Composable
internal fun DebugMenuScreen(
    state: DebugMenuUiState,
    onEvent: (DebugMenuEvent) -> Unit,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDayChart: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val spacing = ThelpyTheme.spacing
    Box(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            ThelpyTopBar(
                title = stringResource(R.string.debug_menu_title),
                large = true,
                showHelp = false,
                showProfile = false,
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag(DEBUG_MENU_LIST_TAG)
                        .verticalScroll(rememberScrollState())
                        .padding(WindowInsets.navigationBars.asPaddingValues())
                        .padding(horizontal = spacing.screenHorizontal, vertical = spacing.l),
                verticalArrangement = Arrangement.spacedBy(spacing.xl),
            ) {
                if (state is DebugMenuUiState.Content) {
                    if (state.api == null || state.sensors == null) {
                        ThelpyBanner(text = stringResource(R.string.debug_menu_remote_banner))
                    }
                    state.api?.let { ApiSection(it, onEvent) }
                    state.sensors?.let { SensorSection(it, onEvent) }
                    state.watchFiles?.let { WatchFilesSection(it) }
                    state.model?.let { ModelSection(it, onEvent, onOpenDayChart) }
                    ClockSection(state.clock, onEvent)
                    DataSection(busy = state.busy, onEvent = onEvent)
                    state.confirmation?.let { DebugConfirmationDialog(it, busy = state.busy, onEvent = onEvent) }
                }
                CatalogRow(
                    title = stringResource(R.string.debug_menu_catalog),
                    caption = stringResource(R.string.debug_menu_catalog_caption),
                    onClick = onOpenCatalog,
                )
            }
        }
        ThelpySnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(spacing.l),
        )
    }
}

/** Mock flavor state, used by previews and screenshot tests. */
@Suppress("MagicNumber") // Sample values.
internal fun sampleDebugMenuState(remote: Boolean = false): DebugMenuUiState.Content =
    DebugMenuUiState.Content(
        api =
            if (remote) {
                null
            } else {
                DebugApiSection(
                    scenarios = listOf("default", "single-widget", "session-day", "therapy-ended"),
                    scenario = "default",
                    latencyOptionsMs = listOf(0L, 300L, 1_500L),
                    latencyMs = 300L,
                    forcedError = ForcedError.NONE,
                )
            },
        sensors =
            if (remote) {
                null
            } else {
                DebugSensorSection(
                    scenarios = listOf("calm-day", "three-moments", "bus-run"),
                    simulation = SensorSimulationState.Running("three-moments", sentBatches = 42, totalBatches = 180),
                    watchConnected = true,
                )
            },
        clock = DebugClockSection(LocalDateTime.of(2026, 3, 5, 16, 30), overridden = true),
        busy = false,
        watchFiles = sampleWatchFiles(),
        model = sampleModelSection(),
    )

/** "Dane z zegarka" sample for previews and screenshots: 1004 files, the newest delivery at 13:59:12. */
@Suppress("MagicNumber") // Sample values.
internal fun sampleWatchFiles(): DebugWatchFilesSection {
    fun at(
        hour: Int,
        minute: Int,
        second: Int = 0,
    ): Instant = LocalDateTime.of(2026, 3, 5, hour, minute, second).atZone(WARSAW_ZONE).toInstant()

    return DebugWatchFilesSection(
        totals = RawWatchFileTotals(count = 1004, bytes = 114_294_784L, lastReceivedAt = at(13, 59, 12)),
        deliveries =
            listOf(
                WatchDelivery(at(13, 59, 12), 5, at(13, 54), at(13, 58), 748_544L),
                WatchDelivery(at(13, 20, 5), 1, at(13, 19), at(13, 19), 153_600L),
                WatchDelivery(at(12, 49, 41), 4, at(12, 45), at(12, 48), 614_400L),
                WatchDelivery(at(12, 20, 33), 3, at(12, 16), at(12, 18), 491_520L),
            ),
        today = LocalDate.of(2026, 3, 5),
    )
}

/**
 * "Model" sample for previews and screenshots: synthetic counts for 2026-03-05 (1200 scored steps, 10.0 h), the newest
 * verdict at 13:59:30. The stages nest as the filters do: each stage keeps a subset of the one before.
 */
@Suppress("MagicNumber") // Sample values.
internal fun sampleModelSection(): DebugModelSection {
    fun at(
        hour: Int,
        minute: Int,
        second: Int = 0,
    ): Instant = LocalDateTime.of(2026, 3, 5, hour, minute, second).atZone(WARSAW_ZONE).toInstant()

    fun signal(
        time: Instant,
        probability: Double,
        persistence: Boolean,
        mutePersistence: Boolean,
        cooldown: Boolean,
    ) = ModelSignal(time, probability, persistence, mutePersistence, cooldown)

    return DebugModelSection(
        switches = ModelSwitches(),
        stats =
            ModelDayStats(
                verdictsToday = 1_680,
                scoredSteps = 1_200,
                scoredHours = 10.0,
                offWristSteps = 480,
                offWristHours = 4.0,
                firedSteps = ModelStageCount(count = 14, perHour = 1.4),
                raw = ModelStageCount(count = 6, perHour = 0.6),
                persistence = ModelStageCount(count = 4, perHour = 0.4),
                mutePersistence = ModelStageCount(count = 3, perHour = 0.3),
                mutePersistenceCooldown = ModelStageCount(count = 3, perHour = 0.3),
                recentSignals =
                    listOf(
                        signal(at(13, 58, 30), 0.91, persistence = true, mutePersistence = true, cooldown = true),
                        signal(at(13, 19), 0.55, persistence = false, mutePersistence = false, cooldown = false),
                        signal(at(12, 41, 30), 0.78, persistence = true, mutePersistence = true, cooldown = true),
                        signal(at(12, 0, 30), 0.62, persistence = true, mutePersistence = false, cooldown = false),
                        signal(at(10, 15), 0.70, persistence = true, mutePersistence = true, cooldown = true),
                        signal(at(9, 2, 30), 0.59, persistence = false, mutePersistence = false, cooldown = false),
                    ),
            ),
        latest =
            ModelVerdict(
                t = at(13, 59, 30),
                probability = 0.37,
                fired = false,
                worn = true,
                onWrist = true,
                imputed = 0,
                motion = 2.1,
                modelId = "app_field",
                modelVersion = "step7-2026-11-25",
                computeMs = 12,
                receivedAt = at(13, 59, 31),
            ),
        today = LocalDate.of(2026, 3, 5),
        personal = PersonalStatus.Fitted(labelled = 24, used = 20, offset = 0.184, fitTime = at(9, 42)),
    )
}

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun DebugMenuScreenPreview() {
    ThelpyTheme { DebugMenuScreen(state = sampleDebugMenuState(), onEvent = {}, onOpenCatalog = {}) }
}

@Preview(name = "remote")
@Composable
private fun DebugMenuScreenRemotePreview() {
    ThelpyTheme { DebugMenuScreen(state = sampleDebugMenuState(remote = true), onEvent = {}, onOpenCatalog = {}) }
}
