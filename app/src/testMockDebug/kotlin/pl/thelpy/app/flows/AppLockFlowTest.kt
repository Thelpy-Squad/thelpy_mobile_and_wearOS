package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.debug.DebugClock
import pl.thelpy.app.lock.AuthResult
import pl.thelpy.app.lock.FakeDeviceAuthenticator
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import java.time.Duration
import javax.inject.Inject

/**
 * T-071 on the real app (mock backend, debug clock, fake prompt): a cold start after onboarding is locked and the
 * prompt opens by itself; unlocking opens Dziś. After 5 minutes in the background the app locks again and returns to
 * the open screen; a cancelled prompt leaves the lock screen, "Odblokuj" opens it again.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class AppLockFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var configRepository: ConfigRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var authenticator: FakeDeviceAuthenticator

    @Inject
    lateinit var debugClock: DebugClock

    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val lockScreen = hasText("Aplikacja jest zablokowana") and isHeading()
    private val today = hasText("Dziś") and isHeading()

    @Before
    fun setUp() {
        hiltRule.inject()
        authenticator.deviceSecure = true
        linkPersona()
    }

    @Test
    fun coldStartIsLocked_andTheFakePromptUnlocksToToday() {
        authenticator.autoResult = null

        launch().use { scenario ->
            await(lockScreen)
            composeRule.onAllNodes(today).assertCountEquals(0)
            assertEquals(1, authenticator.shown)

            scenario.onActivity { authenticator.finish(AuthResult.Success) }

            await(today)
            composeRule.onAllNodes(lockScreen).assertCountEquals(0)
        }
    }

    @Test
    fun fiveMinutesInTheBackgroundLockAgain_andUnlockReturnsToTheOpenScreen() {
        launch().use { scenario ->
            // The prompt answers right away: straight to Dziś.
            await(today)
            click(tab and hasText("Notes"))
            await(hasText("Notes") and isHeading())

            authenticator.autoResult = null
            scenario.moveToState(Lifecycle.State.CREATED)
            debugClock.shiftBy(Duration.ofMinutes(5))
            scenario.moveToState(Lifecycle.State.RESUMED)

            await(lockScreen)
            composeRule.onAllNodes(hasText("Notes") and isHeading()).assertCountEquals(0)
            assertEquals(2, authenticator.shown)

            scenario.onActivity { authenticator.finish(AuthResult.Success) }
            await(hasText("Notes") and isHeading())
        }
    }

    @Test
    fun shortBackgroundDoesNotLock() {
        launch().use { scenario ->
            await(today)
            scenario.moveToState(Lifecycle.State.CREATED)
            debugClock.shiftBy(Duration.ofMinutes(4))
            scenario.moveToState(Lifecycle.State.RESUMED)

            await(today)
            composeRule.onAllNodes(lockScreen).assertCountEquals(0)
            assertEquals(1, authenticator.shown)
        }
    }

    @Test
    fun cancelledPromptKeepsTheLockScreen_andUnlockTriesAgain() {
        authenticator.autoResult = AuthResult.Canceled

        launch().use {
            await(hasText("Odblokowanie zostało przerwane.", substring = true))
            composeRule.onAllNodes(today).assertCountEquals(0)

            authenticator.autoResult = AuthResult.Success
            click(hasText("Odblokuj") and hasClickAction())

            await(today)
            assertEquals(2, authenticator.shown)
        }
    }

    @Test
    fun turnedOffLockOpensTodayWithoutAPrompt() {
        runBlocking { settingsRepository.update { it.copy(appLockEnabled = false) } }

        launch().use {
            await(today)
            assertEquals(0, authenticator.shown)
        }
    }

    private fun linkPersona() {
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            configRepository.refresh().getOrThrow()
            // Since T-043 Dziś opens only after onboarding P06–P09 completed; the lock applies from then on.
            settingsRepository.update { it.copy(onboardingCompleted = true) }
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            Intent(ApplicationProvider.getApplicationContext<Context>(), MainActivity::class.java),
        )

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performClick()
    }

    /** DataStore, Room and the mock backend run off the main thread, which the Compose test clock does not wait for. */
    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
