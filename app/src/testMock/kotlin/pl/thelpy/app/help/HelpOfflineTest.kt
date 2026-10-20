package pl.thelpy.app.help

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.debug.ForcedError
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import javax.inject.Inject

/**
 * T-034 acceptance on the real app graph: with a network error and an empty config cache, P28 shows the bundled list
 * of SPEC §9.4 in order, 112 first.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class HelpOfflineTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var configRepository: ConfigRepository

    @Inject
    lateinit var mockSettings: MockSettings

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun offlineWithoutCacheShowsTheBundledListInOrder() {
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            mockSettings.setForcedError(ForcedError.OFFLINE)
            assertTrue(configRepository.refresh().isFailure)
            assertNull(configRepository.config.first())
        }

        ActivityScenario.launch<MainActivity>(helpDeepLink()).use {
            await(hasText("Pomoc w kryzysie") and isHeading())
            await(hasText("112"))
            assertEquals(BUNDLED_ORDER, BUNDLED_ORDER.sortedBy(::top))
            composeRule.onAllNodes(hasText("Numer alarmowy")).fetchSemanticsNodes().single()
        }
    }

    private fun top(number: String): Float =
        composeRule
            .onAllNodes(hasText(number))
            .fetchSemanticsNodes()
            .single()
            .positionInRoot.y

    private fun helpDeepLink(): Intent {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Intent(Intent.ACTION_VIEW, Uri.parse("thelpy://help"), context, MainActivity::class.java)
    }

    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        val BUNDLED_ORDER = listOf("112", "116 123", "800 70 22 22", "116 111")
    }
}
