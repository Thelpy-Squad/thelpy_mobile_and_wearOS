package pl.thelpy.wear.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.ui.theme.ThelpyWearTheme

/**
 * W-011 Compose tests: the "Zbieraj dane" toggle and the "Usuń dane z zegarka" confirmation. The screen gets a
 * small state holder that applies the events the way [StatusViewModel] does for these flags.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = RobolectricDeviceQualifiers.WearOSLargeRound)
internal class StatusScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<StatusEvent>()
    private var state by mutableStateOf(
        StatusUiState.Content(
            collecting = false,
            measuring = false,
            phoneConnected = true,
            lastSent = null,
            pending = 4,
        ),
    )

    private fun show() {
        compose.setContent {
            ThelpyWearTheme {
                StatusScreen(
                    state = state,
                    onEvent = { event ->
                        events += event
                        state =
                            when (event) {
                                is StatusEvent.SetCollecting -> state.copy(collecting = event.enabled)
                                StatusEvent.RequestDelete -> state.copy(confirmDelete = true)
                                StatusEvent.DismissDelete -> state.copy(confirmDelete = false)
                                StatusEvent.ConfirmDelete -> state.copy(confirmDelete = false, pending = 0)
                                else -> state
                            }
                    },
                )
            }
        }
    }

    @Test
    fun theToggleSwitchesCollectionOnAndOff() {
        show()

        compose.onNodeWithText(COLLECT).assertIsOff().performClick()
        compose.onNodeWithText(COLLECT).assertIsOn().performClick()
        compose.onNodeWithText(COLLECT).assertIsOff()

        assertEquals(listOf(StatusEvent.SetCollecting(true), StatusEvent.SetCollecting(false)), events)
    }

    @Test
    fun deleteAsksFirstAndCancelKeepsTheData() {
        show()

        scrollTo(hasText(DELETE))
        compose.onNodeWithText(DELETE).performClick()
        compose.onNodeWithText(DELETE_TITLE).assertIsDisplayed()
        compose.onNodeWithContentDescription(CANCEL).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(DELETE_TITLE).assertDoesNotExist()
        assertEquals(listOf(StatusEvent.RequestDelete, StatusEvent.DismissDelete), events)
    }

    @Test
    fun confirmingDeleteClearsThePendingData() {
        show()

        scrollTo(hasText(DELETE))
        compose.onNodeWithText(DELETE).performClick()
        compose.onNodeWithContentDescription(CONFIRM).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(DELETE_TITLE).assertDoesNotExist()
        assertEquals(listOf(StatusEvent.RequestDelete, StatusEvent.ConfirmDelete), events)
        scrollTo(hasText(PENDING_NONE))
        compose.onNodeWithText(PENDING_NONE).assertIsDisplayed()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
    }

    private companion object {
        const val PENDING_NONE = "Czeka na wysłanie: 0"
        const val COLLECT = "Zbieraj dane"
        const val DELETE = "Usuń dane z zegarka"
        const val DELETE_TITLE = "Usunąć dane z zegarka?"
        const val CONFIRM = "Usuń"
        const val CANCEL = "Anuluj"
    }
}
