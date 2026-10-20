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
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.LocalDateTime

/** Scroll container of the debug menu (tests scroll to nodes in it). */
internal const val DEBUG_MENU_LIST_TAG = "debug_menu_list"

/** Debug menu wired to [DebugMenuViewModel]; messages from the view model appear as snackbars. */
@Composable
internal fun DebugMenuRoute(
    viewModel: DebugMenuViewModel,
    onOpenCatalog: () -> Unit,
    modifier: Modifier = Modifier,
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
                    ClockSection(state.clock, onEvent)
                    DataSection(busy = state.busy, onEvent = onEvent)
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
    )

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
