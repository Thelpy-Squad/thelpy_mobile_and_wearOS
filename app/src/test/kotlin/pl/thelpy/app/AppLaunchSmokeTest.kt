package pl.thelpy.app

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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

/** T-009: MainActivity starts (splash, Hilt injection, Compose root, placeholder nav host) without crashing. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class AppLaunchSmokeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appLaunchesAndShowsShell() {
        assertEquals(Lifecycle.State.RESUMED, composeRule.activity.lifecycle.currentState)
        composeRule.onNodeWithTag(SHELL_PLACEHOLDER_TAG).assertExists()
    }

    @Test
    fun appSurvivesRecreation() {
        composeRule.activityRule.scenario.recreate()
        composeRule.onNodeWithTag(SHELL_PLACEHOLDER_TAG).assertExists()
    }
}
