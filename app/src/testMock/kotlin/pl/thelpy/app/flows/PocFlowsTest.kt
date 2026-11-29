package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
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
import pl.thelpy.app.BuildConfig
import pl.thelpy.app.MainActivity
import pl.thelpy.app.debug.ForcedError
import pl.thelpy.app.mock.MockScenario
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.app.mock.assumeSimulatedWatch
import pl.thelpy.app.mock.sensors.SensorScenario
import pl.thelpy.app.mock.sensors.SimulatedSensorSource
import pl.thelpy.app.mock.sensors.SimulationPace
import pl.thelpy.app.mock.sensors.awaitDetectionIdle
import pl.thelpy.app.mock.sensors.prepareSimulatedDetection
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import java.time.Clock
import javax.inject.Inject

/**
 * T-036 PoC UI flows on the real app graph with the mock backend (persona P-27) and in-memory Room: onboarding link →
 * Dziś (also in the `single-widget` scenario), the rating flow surviving recreation and an app restart, a marked and a
 * simulated watch moment being described, and Help from the top bar while offline.
 *
 * "Restart" closes the activity and launches a new one: new ViewModels, data read back from Room. The Hilt singleton
 * component (and so the in-memory database) lives for the whole test, like the database file does on a phone.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class PocFlowsTest {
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
    lateinit var momentRepository: MomentRepository

    @Inject
    lateinit var sensorRepository: SensorRepository

    @Inject
    lateinit var simulator: SimulatedSensorSource

    @Inject
    lateinit var workManager: WorkManager

    @Inject
    lateinit var mockSettings: MockSettings

    @Inject
    lateinit var clock: Clock

    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)

    // P17 is the selected "Momenty" sub-tab of the Notes tab (T-050).
    private val momentsSubTab = tab and hasText("Momenty") and isSelected()

    @Before
    fun inject() {
        hiltRule.inject()
    }

    // (1) link → Dziś

    @Test
    fun linkingWithThePersonaCodeOpensDzisDrivenByTheConfig() {
        assumeSimulatedWatch() // the watch step needs the simulator
        launch().use {
            linkThroughOnboarding()

            await(heading("Dziś"))
            await(hasText("Samopoczucie"))
            composeRule.onAllNodes(hasText("Momenty")).assertCountEquals(1)
            await(hasText("Oznacz moment") and hasClickAction())
            // default config: Dziś, Notes (MOMENTS, NOTES) and Terapia (HOMEWORK).
            await(tab and hasText("Terapia"))
            composeRule.onAllNodes(tab).assertCountEquals(3)
        }
    }

    @Test
    fun singleWidgetScenarioLinksToDzisWithoutTabs() {
        assumeSimulatedWatch() // the watch step needs the simulator
        mockSettings.setScenario(MockScenario.SINGLE_WIDGET.id)
        launch().use {
            linkThroughOnboarding()

            await(heading("Dziś"))
            await(hasText("Samopoczucie"))
            composeRule.onAllNodes(tab).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Momenty")).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Oznacz moment")).assertCountEquals(0)
        }
    }

    // (2) rating flow, persisted

    @Test
    fun ratingSurvivesRecreationAndRestart() {
        linkPersona()
        launch().use { scenario ->
            await(heading("Dziś"))
            await(hasText("Jeszcze bez oceny na dziś"))
            click(hasText("Oceń dzień") and hasClickAction())

            await(heading("Co było dziś obecne?"))
            click(checkbox and hasText("Spokój"))
            click(checkbox and hasText("Ulga"))

            // Configuration change mid-flow: the draft lives in the flow's ViewModel and is kept.
            scenario.recreate()
            await(heading("Co było dziś obecne?"))
            composeRule.onNode(checkbox and hasText("Spokój")).assertIsOn()
            composeRule.onNode(checkbox and hasText("Ulga")).assertIsOn()
            click(hasText("Dalej") and hasClickAction())

            await(heading("Jak oceniasz cały dzień?"))
            click(hasContentDescription("Dość dobry"))
            click(hasText("Zapisz") and hasClickAction())

            await(heading("Zapisano ocenę na dziś"))
            click(hasText("Wróć do Dziś") and hasClickAction())
            await(heading("Dziś"))
            await(hasText("Dziś: Dość dobry"))
        }

        // Restart: a new activity reads the rating back from Room.
        launch().use {
            await(heading("Dziś"))
            await(hasText("Dziś: Dość dobry"))
            click(hasText("Zmień ocenę") and hasClickAction())

            await(heading("Co było dziś obecne?"))
            await(checkbox and hasText("Spokój"))
            composeRule.onNode(checkbox and hasText("Spokój")).assertIsOn()
            composeRule.onNode(checkbox and hasText("Ulga")).assertIsOn()
            click(hasText("Dalej") and hasClickAction())
            await(heading("Jak oceniasz cały dzień?"))
            composeRule.onNode(hasContentDescription("Dość dobry")).assertIsSelected()
        }
    }

    // (3) moment → described

    @Test
    fun markedMomentIsDescribedFromTheSnackbarAndListedAsDescribed() {
        linkPersona()
        launch().use {
            await(heading("Dziś"))
            click(hasText("Oznacz moment") and hasClickAction())

            await(hasText("Opisz") and hasClickAction())
            composeRule.onNode(hasText("Opisz") and hasClickAction()).performClick()

            await(heading("Opis momentu"))
            await(hasText("Oznaczony ręcznie"))
            composeRule
                .onNode(hasContentDescription("Co się działo?") and hasSetTextAction())
                .performScrollTo()
                .performTextInput(DESCRIPTION)
            click(checkbox and hasText("niepokój"))
            setArousalSliders()
            click(hasText("Zapisz") and hasClickAction())

            await(heading("Dziś"))
            await(hasText("Nic nie czeka na opis"))
            click(hasText("Zobacz momenty") and hasClickAction())

            await(momentsSubTab)
            await(hasText(DESCRIPTION, substring = true))
            await(hasText("Opisany", substring = true))
        }
        val moment = runBlocking { momentRepository.moments.first().single() }
        assertEquals(MomentSource.MANUAL, moment.source)
        assertEquals(MomentStatus.DESCRIBED, moment.status)
        assertEquals(DESCRIPTION, moment.description)
        assertEquals(setOf(Feelings.UNEASE), moment.feelings)
    }

    @Test
    fun simulatedWatchMomentIsDescribedFromTheList() {
        linkPersona()
        runBlocking {
            settingsRepository.update { it.copy(consents = it.consents.copy(sensorData = true)) }
            prepareSimulatedDetection(sensorRepository, settingsRepository, configRepository, clock)
            simulator.play(SensorScenario.THREE_MOMENTS, SimulationPace.ACCELERATED)
            workManager.awaitDetectionIdle()
            assertEquals(3, momentRepository.moments.first().size)
        }
        launch().use {
            await(heading("Dziś"))
            await(hasText("3 momenty do opisu"))
            click(hasText("Zobacz momenty") and hasClickAction())

            await(momentsSubTab)
            await(hasText("Zegarek") and hasClickAction())
            composeRule
                .onAllNodes(hasText("Zegarek", substring = true) and hasClickAction())
                .onFirst()
                .performScrollTo()
                .performClick()

            await(heading("Opis momentu"))
            await(hasText("Z zegarka"))
            composeRule
                .onNode(hasContentDescription("Co się działo?") and hasSetTextAction())
                .performScrollTo()
                .performTextInput(DESCRIPTION)
            setArousalSliders()
            click(hasText("Zapisz") and hasClickAction())

            // Back on P17 ("Do opisu"): the described moment left the filter, two are still waiting.
            await(momentsSubTab)
            composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
                composeRule.onAllNodes(hasText("Zegarek") and hasClickAction()).fetchSemanticsNodes().size == 2
            }
        }
        val moments = runBlocking { momentRepository.moments.first() }
        assertTrue(moments.all { it.source == MomentSource.WATCH })
        assertEquals(1, moments.count { it.status == MomentStatus.DESCRIBED && it.description == DESCRIPTION })
        assertEquals(2, moments.count { it.status == MomentStatus.TO_DESCRIBE })
    }

    // Help offline

    @Test
    fun helpIsReachableFromDzisWhileOffline() {
        linkPersona()
        mockSettings.setForcedError(ForcedError.OFFLINE)
        launch().use {
            await(heading("Dziś"))
            click(hasText("Pomoc") and hasClickAction())

            await(heading("Pomoc w kryzysie"))
            await(hasText("112"))
            await(hasText("116 123"))
            composeRule.onAllNodes(tab).assertCountEquals(0)
        }
    }

    private fun linkThroughOnboarding() {
        click(hasText("Zaczynamy") and hasClickAction())
        await(heading("Zanim zaczniesz"))
        click(checkbox)
        click(hasText("Dalej") and hasClickAction())

        await(heading("Połącz z terapeutą"))
        composeRule.onNode(hasContentDescription("Kod od terapeuty, 6 znaków")).performTextInput("K7M4QX")
        click(hasText("Połącz") and hasClickAction())

        await(heading("Połączono z: Marta Wiśniewska"))
        click(hasText("Dalej") and hasClickAction())

        // P06–P09 (T-043) with the defaults: simulated watch connected, consents off, app lock on.
        await(heading("Połącz zegarek"))
        await(hasText("Dalej") and hasClickAction())
        click(hasText("Dalej") and hasClickAction())
        await(heading("Zgody"))
        click(hasText("Dalej") and hasClickAction())
        await(heading("Blokada aplikacji"))
        click(hasText("Dalej") and hasClickAction())
        await(heading("Pierwszy tydzień"))
        click(hasText("Przejdź do aplikacji") and hasClickAction())
    }

    private fun linkPersona() {
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            configRepository.refresh().getOrThrow()
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            Intent(ApplicationProvider.getApplicationContext<Context>(), MainActivity::class.java),
        )

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

    /**
     * The arousal field test (debug builds) asks for both sliders before a moment can be saved. With the flag off
     * (release) the describe screen has no sliders, as on main, so there is nothing to set.
     */
    private fun setArousalSliders() {
        if (!BuildConfig.AROUSAL_TEST) return
        listOf("Pobudzenie", "Nastrój").forEach { title ->
            composeRule
                .onNode(hasContentDescription(title))
                .performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(SLIDER_MIDDLE) }
        }
    }

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        val node = composeRule.onNode(matcher)
        val scrollable = composeRule.onAllNodes(matcher and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes()
        if (scrollable.isNotEmpty()) node.performScrollTo()
        node.performClick()
    }

    /** DataStore, Room and the mock backend run off the main thread, which the Compose test clock does not wait for. */
    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val SLIDER_MIDDLE = 50f
        const val DESCRIPTION = "Rozmowa o terminie w pracy."
    }
}
