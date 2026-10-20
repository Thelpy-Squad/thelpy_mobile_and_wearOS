package pl.thelpy.app.lock

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.app.AppSession
import pl.thelpy.app.AppUiState
import pl.thelpy.app.ThelpyApp
import pl.thelpy.app.navigation.TopLevelTab
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** T-071: lock screen copy per state, "Odblokuj" reopens the prompt, nothing of the app is composed while locked. */
@RunWith(AndroidJUnit4::class)
internal class AppLockScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun unlockButtonSendsTheEvent() {
        val events = mutableListOf<AppLockEvent>()
        composeRule.setContent {
            ThelpyTheme { AppLockScreen(state = AppLockUiState.Locked(LockStatus.CANCELED), onEvent = events::add) }
        }

        composeRule.onNode(hasText("Aplikacja jest zablokowana") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Odblokowanie zostało przerwane.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Odblokuj").assertHasClickAction().performClick()

        assertEquals(listOf(AppLockEvent.UnlockClicked), events)
    }

    @Test
    fun lockedOutCopyIsCalm() {
        composeRule.setContent {
            ThelpyTheme { AppLockScreen(state = AppLockUiState.Locked(LockStatus.LOCKED_OUT), onEvent = {}) }
        }

        composeRule.onNodeWithText("Odczekaj chwilę i spróbuj ponownie.", substring = true).assertIsDisplayed()
    }

    @Test
    fun lockedAppComposesOnlyTheLockScreen() {
        composeRule.setContent {
            ThelpyApp(
                uiState = AppUiState.Content(session = AppSession.SIGNED_OUT, tabs = listOf(TopLevelTab.TODAY)),
                lockState = AppLockUiState.Locked(LockStatus.WAITING),
            )
        }

        composeRule.onNode(hasText("Aplikacja jest zablokowana") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Odblokuj, aby zobaczyć swoje oceny i notatki.").assertIsDisplayed()
        // P01 (the start of a signed-out app) is not there underneath.
        composeRule.onAllNodes(hasText("Zaczynamy")).fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }
}
