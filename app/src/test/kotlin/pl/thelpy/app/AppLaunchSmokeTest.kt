package pl.thelpy.app

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T-009/T-030: MainActivity starts (splash, Hilt injection, Compose root, nav host) on onboarding without a session. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class AppLaunchSmokeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunchesOnOnboarding() {
        assertEquals(Lifecycle.State.RESUMED, composeRule.activity.lifecycle.currentState)
        awaitWelcome()
    }

    @Test
    fun appSurvivesRecreation() {
        awaitWelcome()
        composeRule.activityRule.scenario.recreate()
        awaitWelcome()
    }

    private fun awaitWelcome() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("Zaczynamy") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
