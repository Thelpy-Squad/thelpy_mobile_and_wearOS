package pl.thelpy.app.navigation

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.BuildConfig
import pl.thelpy.app.MainActivity
import pl.thelpy.app.mock.MockScenario
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import java.time.Instant
import javax.inject.Inject

/**
 * T-030 acceptance on the real app graph (mock backend, persona P-27). Assertions use what the real screens keep from
 * SPEC §5.2 (P01 "Zaczynamy", top bar headings "Dziś" / "Terapia" / "Pomoc w kryzysie", bottom tabs), so they hold
 * when the placeholders are replaced.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class AppNavigationTest {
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

    @Inject
    lateinit var arousalTest: ArousalTestRepository

    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val welcome = hasText("Zaczynamy") and hasClickAction()

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun noSessionOpensOnboarding() {
        launch().use {
            await(welcome)
            composeRule.onAllNodes(tab).assertCountEquals(0)
        }
    }

    @Test
    fun sessionOpensTodayWithTabsFromConfig() {
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            // default config: 4 known widgets, INSIGHT disabled, unknown MEDITATION_V2 enabled → exactly 3 tabs.
            await(tab and hasText("Terapia"))
            composeRule.onAllNodes(tab).assertCountEquals(3)
            composeRule.onAllNodes(tab and hasText("Notes")).assertCountEquals(1)
        }
    }

    @Test
    fun singleWidgetScenarioHidesTabs() {
        mockSettings.setScenario(MockScenario.SINGLE_WIDGET.id)
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            composeRule.onAllNodes(tab).assertCountEquals(0)
        }
    }

    @Test
    fun tabsSwitchBetweenRoots() {
        linkPersona()
        launch().use {
            await(tab and hasText("Terapia"))
            composeRule.onNode(tab and hasText("Terapia")).performClick()
            await(heading("Terapia"))
            composeRule.onNode(tab and hasText("Dziś")).performClick()
            await(heading("Dziś"))
        }
    }

    @Test
    fun helpIsReachableFromTheTopBar() {
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            composeRule.onNode(hasText("Pomoc") and hasClickAction()).performClick()
            await(heading("Pomoc w kryzysie"))
            composeRule.onAllNodes(tab).assertCountEquals(0)
        }
    }

    @Test
    fun helpDeepLinkOpensHelpWithoutSession() {
        launch(deepLink("thelpy://help")).use {
            await(heading("Pomoc w kryzysie"))
        }
    }

    @Test
    fun helpDeepLinkOpensHelpWithSession() {
        linkPersona()
        launch(deepLink("thelpy://help")).use {
            await(heading("Pomoc w kryzysie"))
        }
    }

    @Test
    fun surveyDeepLinkOpensTheSurvey() {
        // The repository ignores RANDOM prompts with the flag off (release), so there is no survey to open.
        assumeTrue(BuildConfig.AROUSAL_TEST)
        linkPersona()
        runBlocking { arousalTest.onRandomPrompted(SURVEY_ID, Instant.parse("2026-03-02T09:00:00Z")) }
        launch(deepLink("thelpy://survey/$SURVEY_ID")).use {
            await(heading("Jak się teraz czujesz?"))
            await(hasText("Nie teraz") and hasClickAction())
        }
    }

    @Test
    fun surveyDeepLinkForAnUnknownSurveyShowsNotFound() {
        linkPersona()
        launch(deepLink("thelpy://survey/random-2026-03-02-9")).use {
            await(hasText("Ta ankieta jest już nieaktualna."))
        }
    }

    @Test
    fun surveyDeepLinkWithoutSessionFallsBackToOnboarding() {
        launch(deepLink("thelpy://survey/$SURVEY_ID")).use {
            await(welcome)
        }
    }

    @Test
    fun mainDeepLinkWithoutSessionFallsBackToOnboarding() {
        launch(deepLink("thelpy://task/task-1")).use {
            await(welcome)
        }
    }

    @Test
    fun signingOutReturnsToOnboarding() {
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            runBlocking { sessionRepository.signOut() }
            await(welcome)
        }
    }

    private fun linkPersona() {
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            configRepository.refresh().getOrThrow()
        }
    }

    private fun launch(intent: Intent = Intent(context(), MainActivity::class.java)): ActivityScenario<MainActivity> =
        ActivityScenario.launch(intent)

    private fun deepLink(uri: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(uri), context(), MainActivity::class.java)

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

    /** The session is read from DataStore off the main thread, which the Compose test clock does not wait for. */
    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val SURVEY_ID = "random-2026-03-02-0"
    }
}
