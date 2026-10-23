package pl.thelpy.wear.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.sensing.TrackerProblem

/** W-011 screenshots of every status and permissions state; run on a large and a small round watch. */
internal abstract class StatusScreenshots {
    private val collecting =
        StatusUiState.Content(
            collecting = true,
            measuring = true,
            phoneConnected = true,
            lastSent = "14:05",
            pending = 3,
        )

    private fun status(
        name: String,
        state: StatusUiState,
        centerItem: Int = 1,
    ) {
        captureWear(name) {
            StatusScreen(
                state = state,
                onEvent = {},
                listState = rememberScalingLazyListState(initialCenterItemIndex = centerItem),
            )
        }
    }

    @Test
    fun collectingWithThePhoneConnected() {
        status("status_collecting_on", collecting, centerItem = LINES)
    }

    @Test
    fun notCollectingWithoutAPhone() {
        status(
            "status_collecting_off_no_phone",
            StatusUiState.Content(
                collecting = false,
                measuring = false,
                phoneConnected = false,
                lastSent = null,
                pending = 0,
            ),
            centerItem = LINES,
        )
    }

    @Test
    fun theTopOfTheList() {
        status("status_top", collecting, centerItem = 0)
    }

    @Test
    fun pendingBatchesWithoutAPhone() {
        status("status_pending", collecting.copy(phoneConnected = false, pending = 27), centerItem = PENDING)
    }

    @Test
    fun aTrackerProblem() {
        status(
            "status_tracker_problem",
            collecting.copy(measuring = false, trackerProblems = listOf(TrackerProblem.DEVELOPER_MODE)),
            centerItem = PENDING + 1,
        )
    }

    @Test
    fun missingPermissions() {
        status(
            "status_needs_permissions",
            collecting.copy(measuring = false, needsPermissions = true),
            centerItem = PENDING + 2,
        )
    }

    @Test
    fun theActions() {
        status("status_actions", collecting, centerItem = PENDING + 2)
    }

    @Test
    fun theDeleteConfirmation() {
        captureWear("status_delete_confirmation") { DeleteConfirmationContent(onConfirm = {}, onDismiss = {}) }
    }

    @Test
    fun loading() {
        status("status_loading", StatusUiState.Loading, centerItem = 0)
    }

    @Test
    fun permissionsExplained() {
        captureWear("permissions_explain") {
            PermissionsScreen(
                state = PermissionsUiState.Explain(PermissionGroup.entries),
                onContinue = {},
                onOpenSettings = {},
                onBack = {},
                listState = rememberScalingLazyListState(initialCenterItemIndex = 1),
            )
        }
    }

    @Test
    fun permissionGroupsAndTheButton() {
        captureWear("permissions_explain_end") {
            PermissionsScreen(
                state = PermissionsUiState.Explain(PermissionGroup.entries),
                onContinue = {},
                onOpenSettings = {},
                onBack = {},
                listState = rememberScalingLazyListState(initialCenterItemIndex = 2 + PermissionGroup.entries.size - 1),
            )
        }
    }

    @Test
    fun permissionsDenied() {
        captureWear("permissions_denied") {
            PermissionsScreen(state = PermissionsUiState.Denied, onContinue = {}, onOpenSettings = {}, onBack = {})
        }
    }

    private companion object {
        /** List index of "Pomiar" (after the title and the toggle). */
        const val LINES = 3

        /** List index of "Czeka na wysłanie". */
        const val PENDING = 5
    }
}

/**
 * "Zapisano moment" after the in-app button: the confirmation animates in, so it is captured from a compose rule
 * after its entry animation instead of on the first frame.
 */
internal abstract class MomentSavedScreenshots {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aMomentWasSaved() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            WearScreenshotFrame {
                StatusScreen(
                    state =
                        StatusUiState.Content(
                            collecting = true,
                            measuring = true,
                            phoneConnected = true,
                            lastSent = "14:05",
                            pending = 3,
                            momentSaved = true,
                        ),
                    onEvent = {},
                )
            }
        }
        compose.mainClock.advanceTimeBy(ENTRY_ANIMATION_MILLIS)
        compose.onRoot().captureRoboImage(wearScreenshotPath("status_moment_saved"))
    }

    private companion object {
        const val ENTRY_ANIMATION_MILLIS = 1_000L
    }
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
internal class MomentSavedScreenshotLargeTest : MomentSavedScreenshots()

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSSmallRound)
internal class MomentSavedScreenshotSmallTest : MomentSavedScreenshots()

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
internal class StatusScreenshotLargeTest : StatusScreenshots()

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSSmallRound)
internal class StatusScreenshotSmallTest : StatusScreenshots()
