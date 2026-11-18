package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.debug.DebugClock
import pl.thelpy.app.mock.MockScenario
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * T-053 on the real app with the mock backend and the debug clock (`session-day` scenario, session today 17:00):
 * P27 never shows the note text (backend API 1.1.0 has no shared-note endpoint, D-096) and follows the session-day
 * choice; after the session the cycle opens read-only in P26.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SessionPreviewFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var configRepository: ConfigRepository

    @Inject
    lateinit var notesRepository: NotesRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var mockSettings: MockSettings

    @Inject
    lateinit var debugClock: DebugClock

    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun preview_keepsTheNoteOnThePhone_andTheArchiveOpensTheCycleReadOnly() {
        debugClock.setTo(warsaw(2026, 3, 5, 10, 0))
        mockSettings.setScenario(MockScenario.SESSION_DAY.id)
        linkPersona()
        runBlocking { notesRepository.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy") }

        launch().use {
            openNotesTab()
            await(hasText(SHEET_TITLE))
            click(hasText("Zostaw dla siebie") and hasClickAction())

            // Private: P27 says when the therapist sees it, and the note stays on the phone.
            scrollAndClick(hasText("Co zobaczy terapeuta") and hasClickAction())
            await(hasText("Dziś sesja o 17:00. Terapeuta widzi to w widoku sesji."))
            await(hasText("Notatka zostaje tylko dla Ciebie."))
            composeRule.waitForIdle()
            composeRule.onAllNodes(hasText("Dużo pracy")).assertCountEquals(0)
            click(hasContentDescription("Wróć"))

            // At session: P27 says so, still without the note text.
            scrollAndClick(hasText("Zmień") and hasClickAction()) // P24 kept its scroll position.
            composeRule.onAllNodes(hasText("Pokaż w widoku sesji") and hasClickAction()).assertCountEquals(0)
            click(hasText("Otworzę na sesji") and hasClickAction())
            await(hasText("Otworzysz notatkę na sesji."))
            scrollAndClick(hasText("Co zobaczy terapeuta") and hasClickAction())
            await(hasText("Notatka zostaje na telefonie — otworzysz ją na sesji."))
            composeRule.waitForIdle()
            composeRule.onAllNodes(hasText("Dużo pracy")).assertCountEquals(0)
        }

        // After the session: the cycle opens read-only from Archiwum.
        debugClock.setTo(warsaw(2026, 3, 5, 17, 1))
        launch().use {
            openNotesTab()
            click(tab and hasText("Archiwum"))
            click(hasText("Sesja 5 marca 2026") and hasClickAction())
            await(hasText("Ta notatka nie została wysłana — była tylko na telefonie."))
            await(hasText("Notatka z archiwum jest tylko do odczytu."))
            await(hasText("Dużo pracy") and !hasSetTextAction())
        }
        assertEquals(1, runBlocking { notesRepository.archivedCycles.first() }.size)
    }

    private fun openNotesTab() {
        await(hasText("Dziś") and isHeading())
        click(tab and hasText("Notes"))
        await(hasText("Notes") and isHeading())
    }

    private fun linkPersona() {
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            configRepository.refresh().getOrThrow()
            // Since T-043 Dziś opens only after onboarding P06–P09 completed.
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

    private fun scrollAndClick(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performScrollTo().performClick()
    }

    /** DataStore, Room and the mock backend run off the main thread, which the Compose test clock does not wait for. */
    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun warsaw(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
    ) = ZonedDateTime.of(year, month, day, hour, minute, 0, 0, WARSAW_ZONE).toInstant()

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val SHEET_TITLE = "Dziś sesja o 17:00. Co zrobić z notesem?"
    }
}
