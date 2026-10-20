package pl.thelpy.app.onboarding

import android.content.Intent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.mock.MockScenario
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.datastore.AuthTokens
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.datastore.StoredSession
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/**
 * T-045 acceptance on the real app with the mock backend: the server rejects the session and its refresh token
 * (`session-expired` scenario) → the tokens are cleared, P03 explains the expiry, ratings and notes stay on the
 * phone, and linking again with the persona code works.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SessionExpiryFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject lateinit var mockSettings: MockSettings

    @Inject lateinit var sessionStore: SessionStore

    @Inject lateinit var ratingRepository: RatingRepository

    @Inject lateinit var notesRepository: NotesRepository

    private val day = LocalDate.of(2026, 3, 2)

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            sessionStore.save(
                StoredSession(
                    patientId = "patient-27",
                    alias = "P-27",
                    tokens = AuthTokens("mock-access-token-p27", "mock-refresh-token-p27", Instant.EPOCH),
                ),
            )
            ratingRepository.save(Rating(day, face = 4, feelings = setOf(Feelings.CALM, Feelings.TIREDNESS)))
            notesRepository.saveSection(key = "week", title = "Co się wydarzyło w tym tygodniu", text = "Spacer")
        }
        mockSettings.setScenario(MockScenario.SESSION_EXPIRED.id)
    }

    @Test
    fun expiredSessionShowsLinkScreenAndKeepsPrivateData() {
        launch().use {
            // Linked at start: the config refresh gets 401, the refresh token is rejected as well.
            await(hasText("Połączenie z terapeutą wygasło"))
            await(hasText("Wpisz kod od terapeuty") and isHeading())
            // P03 is the only screen now: no way back into the main graph.
            composeRule.onAllNodes(hasContentDescription("Wróć")).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Dziś") and isHeading()).assertCountEquals(0)

            runBlocking {
                assertNull(sessionStore.session.first())
                assertEquals(4, ratingRepository.observeRating(day).first()?.face)
                val note = notesRepository.activeNote.first()
                assertEquals("Spacer", note?.sections?.single { it.key == "week" }?.text)
            }

            // The therapist gives a new code: linking works again and the data is still there.
            mockSettings.setScenario(MockScenario.DEFAULT.id)
            composeRule.onNode(hasContentDescription("Kod od terapeuty, 6 znaków")).performTextInput("K7M4QX")
            composeRule.onNode(hasText("Połącz") and hasClickAction()).performClick()
            await(hasText("Połączono z: Marta Wiśniewska") and isHeading())
            runBlocking { assertEquals(4, ratingRepository.observeRating(day).first()?.face) }
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java))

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
