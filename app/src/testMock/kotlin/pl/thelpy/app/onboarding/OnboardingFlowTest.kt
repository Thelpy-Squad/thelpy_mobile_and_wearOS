package pl.thelpy.app.onboarding

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.mock.assumeSimulatedWatch
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.Consents
import javax.inject.Inject

/**
 * T-031 acceptance on the real app with the mock backend (persona P-27): entering `K7M4QX` leads to P05 with
 * "Marta Wiśniewska" and the 4 pilot widgets; the enabled unknown type `MEDITATION_V2` of the fixture is not shown.
 * T-043: P05 continues through P06–P09 to Dziś, the consents and the completion flag are stored, and the next start
 * opens Dziś; a linked phone without the flag resumes at P06.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class OnboardingFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
    private val codeField = hasContentDescription("Kod od terapeuty, 6 znaków")
    private val widgetRow = hasTestTag("onboarding_linked_widget")

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun personaCodeLinksAndShowsTherapistWithFourWidgets() {
        assumeSimulatedWatch() // the watch step needs the simulator
        launch().use {
            await(hasText("Zaczynamy") and hasClickAction())
            composeRule.onNode(hasText("Zaczynamy") and hasClickAction()).performClick()

            await(heading("Zanim zaczniesz"))
            composeRule.onNode(checkbox).performScrollTo().performClick()
            composeRule.onNode(hasText("Dalej") and hasClickAction()).performClick()

            await(heading("Połącz z terapeutą"))
            composeRule.onNode(codeField).performTextInput("K7M4QX")
            composeRule.onNode(hasText("Połącz") and hasClickAction()).performClick()

            await(heading("Połączono z: Marta Wiśniewska"))
            composeRule.onAllNodes(widgetRow).assertCountEquals(4)
            composeRule.onAllNodes(hasText("MEDITATION", substring = true)).assertCountEquals(0)

            composeRule.onNode(hasText("Dalej") and hasClickAction()).performClick()

            // P06: the simulated watch of the mock flavor is connected.
            await(heading("Połącz zegarek"))
            await(hasText("Połączono: Galaxy Watch8 (symulator)"))
            click(hasText("Dalej") and hasClickAction())

            // P07: sensor data and moment counters on, notifications stay off (no permission request).
            await(heading("Zgody"))
            click(hasText("Dane z czujników") and isToggleable())
            click(hasText("Liczniki momentów na serwerze") and isToggleable())
            click(hasText("Dalej") and hasClickAction())

            // P08: app lock stays on (default).
            await(heading("Blokada aplikacji"))
            click(hasText("Dalej") and hasClickAction())

            await(heading("Pierwszy tydzień"))
            await(hasText("Przez 7 dni zegarek poznaje Twój spokój."))
            click(hasText("Przejdź do aplikacji") and hasClickAction())
            await(heading("Dziś"))
            // Dziś is the only entry: no way back into the onboarding.
            composeRule.onAllNodes(hasContentDescription("Wróć")).assertCountEquals(0)
        }

        val settings = runBlocking { settingsRepository.settings.first() }
        assertTrue(settings.onboardingCompleted)
        assertTrue(settings.appLockEnabled)
        assertEquals(Consents(notifications = false, sensorData = true, momentCounters = true), settings.consents)

        // Next start: Dziś right away.
        launch().use { await(heading("Dziś")) }
        composeRule.onAllNodes(heading("Połącz zegarek")).assertCountEquals(0)
    }

    @Test
    fun linkedWithoutCompletedOnboardingResumesAtTheWatchStep() {
        assumeSimulatedWatch() // the watch step needs the simulator
        runBlocking { sessionRepository.link("K7M4QX").getOrThrow() }

        launch().use {
            await(heading("Połącz zegarek"))
            composeRule.onAllNodes(hasText("Zaczynamy")).assertCountEquals(0)
            click(hasText("Dalej") and hasClickAction())
            await(heading("Zgody"))
            click(hasText("Dalej") and hasClickAction())
            await(heading("Blokada aplikacji"))
            click(hasText("Dalej") and hasClickAction())
            click(hasText("Przejdź do aplikacji") and hasClickAction())
            await(heading("Dziś"))
        }
    }

    @Test
    fun expiredCodeIsExplained() {
        launch().use {
            await(hasText("Zaczynamy") and hasClickAction())
            composeRule.onNode(hasText("Zaczynamy") and hasClickAction()).performClick()
            await(heading("Zanim zaczniesz"))
            composeRule.onNode(checkbox).performScrollTo().performClick()
            composeRule.onNode(hasText("Dalej") and hasClickAction()).performClick()

            await(heading("Połącz z terapeutą"))
            composeRule.onNode(codeField).performTextInput("EXP123")
            composeRule.onNode(hasText("Połącz") and hasClickAction()).performClick()

            await(hasText("Kod wygasł. Poproś o nowy na sesji."))
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java),
        )

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

    /** Scrolls only nodes inside the scrollable content; the bottom-bar actions are always visible. */
    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        val node = composeRule.onNode(matcher)
        val scrollable = composeRule.onAllNodes(matcher and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes()
        if (scrollable.isNotEmpty()) node.performScrollTo()
        node.performClick()
    }

    /** DataStore and the mock backend run off the main thread, which the Compose test clock does not wait for. */
    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
