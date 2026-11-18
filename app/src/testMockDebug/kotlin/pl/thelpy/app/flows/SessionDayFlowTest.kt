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
import pl.thelpy.core.model.NoteShareMode
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * T-052 on the real app with the mock backend and the debug clock: on session day (`session-day` scenario, session
 * today 17:00) the Notes tab shows P25 once. Backend API 1.1.0 has no shared-note endpoint, so P25 offers no
 * "Pokaż w widoku sesji" (D-096); after 17:00 the cycle is in the archive and a new one starts. On another day there
 * is no sheet.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SessionDayFlowTest {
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
    fun sessionDay_sheetOnce_withoutSharing_andTheCycleIsArchivedAt17() {
        debugClock.setTo(warsaw(2026, 3, 5, 10, 0))
        mockSettings.setScenario(MockScenario.SESSION_DAY.id)
        linkPersona()
        runBlocking { notesRepository.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy") }

        launch().use {
            openNotesTab()
            await(hasText(SHEET_TITLE))
            composeRule.onAllNodes(hasText("Pokaż w widoku sesji") and hasClickAction()).assertCountEquals(0)
            click(hasText("Otworzę na sesji") and hasClickAction())

            await(hasText("Otworzysz notatkę na sesji."))
            composeRule.onAllNodes(hasText(SHEET_TITLE)).assertCountEquals(0)
        }
        val shared = runBlocking { notesRepository.activeNote.first() }
        assertEquals(NoteShareMode.AT_SESSION, shared?.cycle?.shareMode)

        // Same day, new launch: no sheet again; the card shows the choice.
        launch().use {
            openNotesTab()
            await(hasText("Dziś sesja o 17:00") and isHeading())
            composeRule.onAllNodes(hasText(SHEET_TITLE)).assertCountEquals(0)
        }

        // The session has started: the cycle is archived and read-only, a new empty one is active.
        debugClock.setTo(warsaw(2026, 3, 5, 17, 1))
        launch().use {
            openNotesTab()
            await(hasText("Co się wydarzyło w tym tygodniu") and isHeading())
            composeRule.onAllNodes(hasText("Dziś sesja o 17:00") and isHeading()).assertCountEquals(0)
            click(tab and hasText("Archiwum"))
            await(hasText("Sesja 5 marca 2026"))
        }
        val archived = runBlocking { notesRepository.archivedCycles.first().single() }
        assertEquals(shared?.cycle?.id, archived.id)
        assertEquals(NoteShareMode.AT_SESSION, archived.shareMode)
        assertNull(runBlocking { notesRepository.activeNote.first() }?.sections?.firstOrNull())
    }

    @Test
    fun notSessionDay_noSheet() {
        debugClock.setTo(warsaw(2026, 3, 2, 10, 0)) // Monday; persona sessions are on Thursdays.
        linkPersona()

        launch().use {
            openNotesTab()
            await(hasText("Co się wydarzyło w tym tygodniu") and isHeading())
            composeRule.onAllNodes(hasText("Co zrobić z notesem?", substring = true)).assertCountEquals(0)
        }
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
