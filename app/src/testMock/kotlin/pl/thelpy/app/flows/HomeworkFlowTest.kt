package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.TaskRepository
import java.time.Clock
import javax.inject.Inject

/**
 * T-041 on the real app graph with the mock backend (persona P-27): Terapia tab → task → "Zrobione" with a note
 * (stored for upload with today's date), and the task deep link `thelpy://task/{id}` used by reminders (T-042).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class HomeworkFlowTest {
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
    lateinit var taskRepository: TaskRepository

    @Inject
    lateinit var clock: Clock

    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            configRepository.refresh().getOrThrow()
            taskRepository.refresh().getOrThrow()
        }
    }

    @Test
    fun terapiaTab_openTask_markDoneWithNote() {
        launch(Intent(context(), MainActivity::class.java)).use {
            click(tab and hasText("Terapia"))
            await(heading("Terapia"))
            await(hasText("Zadania domowe"))
            click(hasText("Oddech 4-7-8"))

            await(heading("Oddech 4-7-8"))
            composeRule.onNode(hasSetTextAction()).performTextInput(NOTE)
            click(hasText("Zrobione") and hasClickAction())
            await(hasText("Zrobione dziś"))
            await(hasText(NOTE))

            val completion = runBlocking { taskRepository.observeCompletionsForTask(BREATHING_ID).first().single() }
            assertEquals(clock.today(), completion.date)
            assertEquals(NOTE, completion.note)
        }
    }

    @Test
    fun taskDeepLink_opensTheTask() {
        val intent =
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("thelpy://task/$WALK_ID"),
            ).setClass(context(), MainActivity::class.java)
        launch(intent).use {
            await(heading("Spacer bez telefonu"))
            await(hasText("Co najmniej 20 minut."))
        }
    }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun launch(intent: Intent): ActivityScenario<MainActivity> = ActivityScenario.launch(intent)

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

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
        const val NOTE = "Druga runda była spokojniejsza."
        const val BREATHING_ID = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01"
        const val WALK_ID = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e03"
    }
}
