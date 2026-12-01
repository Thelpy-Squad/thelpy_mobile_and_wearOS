package pl.thelpy.wear.debug

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.sensing.TrackerKind
import pl.thelpy.wear.ui.DebugInfo
import pl.thelpy.wear.ui.DebugItems
import pl.thelpy.wear.ui.StatusEvent
import pl.thelpy.wear.ui.StatusScreen
import pl.thelpy.wear.ui.StatusUiState
import pl.thelpy.wear.ui.captureWear
import pl.thelpy.wear.ui.theme.ThelpyWearTheme

/**
 * W-011, debug builds: the debug panel at the end of the status list (samples/min, dropped, sent verdicts, interval
 * chips).
 */
internal abstract class DebugPanelScreenshots {
    private val state =
        StatusUiState.Content(
            collecting = true,
            measuring = true,
            phoneConnected = true,
            lastSent = "14:05",
            pending = 3,
            debug =
                DebugInfo(
                    samplesPerMinute =
                        mapOf(TrackerKind.HEART_RATE to 58, TrackerKind.EDA to 240, TrackerKind.ACCELEROMETER to 1500),
                    droppedBatches = 2,
                    droppedMarks = 0,
                    sendIntervalMinutes = 1,
                    sentVerdicts = 128,
                ),
        )

    private val panel: DebugItems = { info, onSet -> debugPanelItems(info, onSet) }

    /** The interval label: after the header, one line per tracker, the two dropped counters and the sent verdicts. */
    private val intervalLabelIndex = DEBUG_HEADER + 1 + TrackerKind.entries.size + 3

    @Test
    fun theRates() {
        captureWear("status_debug_rates") {
            StatusScreen(
                state = state,
                onEvent = {},
                listState = rememberScalingLazyListState(initialCenterItemIndex = DEBUG_HEADER + 2),
                debugItems = panel,
            )
        }
    }

    @Test
    fun theSendIntervalChoices() {
        captureWear("status_debug_interval") {
            StatusScreen(
                state = state,
                onEvent = {},
                listState = rememberScalingLazyListState(initialCenterItemIndex = intervalLabelIndex),
                debugItems = panel,
            )
        }
    }

    private companion object {
        /** Title, toggle, four lines, "Oznacz moment", "Usuń dane z zegarka", then the panel. */
        const val DEBUG_HEADER = 8
    }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
internal class DebugPanelScreenshotLargeTest : DebugPanelScreenshots()

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSSmallRound)
internal class DebugPanelScreenshotSmallTest : DebugPanelScreenshots()

/** Tapping a chip sets that interval. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
internal class DebugPanelTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aChipSetsTheSendInterval() {
        val events = mutableListOf<StatusEvent>()
        compose.setContent {
            ThelpyWearTheme {
                StatusScreen(
                    state =
                        StatusUiState.Content(
                            collecting = false,
                            measuring = false,
                            phoneConnected = false,
                            lastSent = null,
                            pending = 0,
                            debug = DebugInfo(emptyMap(), 0, 0, sendIntervalMinutes = 5),
                        ),
                    onEvent = { events += it },
                    debugItems = { info, onSet -> debugPanelItems(info, onSet) },
                )
            }
        }

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription("15 min"))
        compose.onNodeWithContentDescription("15 min").performClick()

        assertEquals(listOf(StatusEvent.SetSendInterval(15)), events)
    }
}
