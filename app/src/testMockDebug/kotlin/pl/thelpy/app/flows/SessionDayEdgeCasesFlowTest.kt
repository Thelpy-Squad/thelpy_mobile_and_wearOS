package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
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
import org.junit.Assert.assertTrue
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
 * T-054 on the real app with the mock backend and the debug clock: a session on the DST day (Sunday 29 March 2026,
 * `session-day` scenario) and therapy ended in the middle of a cycle on the session day (`therapy-ended`, which drops
 * the session from the config).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SessionDayEdgeCasesFlowTest {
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
    fun dstDay_sheetAt17LocalTime_andTheCycleIsArchivedAt17Cest() {
        debugClock.setTo(warsaw(2026, 3, 29, 10, 0))
        mockSettings.setScenario(MockScenario.SESSION_DAY.id)
        linkPersona()

        launch().use {
            openNotesTab()
            await(hasText(SHEET_TITLE))
            click(hasText("Otworzę na sesji") and hasClickAction())
            await(hasText("Otworzysz notatkę na sesji."))
        }

        debugClock.setTo(warsaw(2026, 3, 29, 16, 59))
        launch().use {
            openNotesTab()
            await(hasText("Dziś sesja o 17:00") and isHeading())
        }
        assertTrue(runBlocking { notesRepository.archivedCycles.first() }.isEmpty())

        debugClock.setTo(warsaw(2026, 3, 29, 17, 0))
        launch().use {
            openNotesTab()
            click(tab and hasText("Archiwum"))
            await(hasText("Sesja 29 marca 2026"))
        }
        assertEquals(
            NoteShareMode.AT_SESSION,
            runBlocking { notesRepository.archivedCycles.first() }.single().shareMode,
        )
    }

    @Test
    fun therapyEndedOnTheSessionDay_noSheet_theNoteIsReadOnly_andThePreviewHasNoSession() {
        debugClock.setTo(warsaw(2026, 3, 5, 9, 0))
        mockSettings.setScenario(MockScenario.SESSION_DAY.id)
        linkPersona()
        runBlocking { notesRepository.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy") }

        mockSettings.setScenario(MockScenario.THERAPY_ENDED.id)
        runBlocking { configRepository.refresh().getOrThrow() }
        launch().use {
            openNotesTab()
            await(hasText("Terapia została zakończona. Notatka jest tylko do odczytu."))
            await(hasText("Dużo pracy") and !hasSetTextAction())
            composeRule.onAllNodes(hasText(SHEET_TITLE)).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Dziś sesja o 17:00") and isHeading()).assertCountEquals(0)

            composeRule.onNode(hasText("Co zobaczy terapeuta") and hasClickAction()).performScrollTo().performClick()
            await(hasText("Terapia została zakończona. Nie ma zaplanowanej sesji."))
        }

        // (Later that day the mock's `therapy-ended` config moves its past session to today 17:00, so the "never
        // archived" part is covered by SessionDayEdgeCasesTest in :core:data.)
        assertTrue(runBlocking { notesRepository.archivedCycles.first() }.isEmpty())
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
            // Since T-043 Dziś opens only after onboarding P06–P09 completed (D-041).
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
