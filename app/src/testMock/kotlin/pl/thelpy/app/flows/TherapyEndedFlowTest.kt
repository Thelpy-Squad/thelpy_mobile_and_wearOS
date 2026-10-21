package pl.thelpy.app.flows

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity
import pl.thelpy.app.mock.MockScenario
import pl.thelpy.app.mock.MockSettings
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.TherapyStatus
import java.time.Clock
import javax.inject.Inject

/**
 * T-074 P32 in the mock `therapy-ended` scenario: Dziś shows the banner without actions, the patient's data opens
 * read-only (rating flow, moment), and the profile still offers "Usuń wszystkie moje dane", which works.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class TherapyEndedFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var settingsRepository: SettingsRepository

    @Inject lateinit var configRepository: ConfigRepository

    @Inject lateinit var momentRepository: MomentRepository

    @Inject lateinit var ratingRepository: RatingRepository

    @Inject lateinit var mockSettings: MockSettings

    @Inject lateinit var clock: Clock

    @Before
    fun setUp() {
        hiltRule.inject()
        mockSettings.setScenario(MockScenario.THERAPY_ENDED.id)
        runBlocking {
            sessionRepository.link("K7M4QX").getOrThrow()
            settingsRepository.update { it.copy(onboardingCompleted = true) }
            configRepository.refresh().getOrThrow()
            assertEquals(TherapyStatus.ENDED, configRepository.config.first()?.therapyStatus)
        }
    }

    @Test
    fun dzisShowsTheBannerWithoutActionsAndDeleteStillWorks() {
        launch().use {
            await(heading("Dziś"))
            await(hasText(ENDED, substring = true))
            composeRule.onAllNodes(hasText("Oznacz moment")).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Oceń dzień")).assertCountEquals(0)

            click(hasContentDescription("Profil i prywatność") and hasClickAction())
            await(heading("Profil i prywatność"))
            await(hasText(ENDED, substring = true))
            click(hasText("Usuń wszystkie moje dane") and hasClickAction())
            click(hasText("Usuń dane") and hasClickAction())

            await(hasText("Zaczynamy") and hasClickAction())
        }
        runBlocking { assertEquals(SessionState.SignedOut, sessionRepository.state.first()) }
    }

    @Test
    fun theRatingLinkOpensARatingFlowThatCannotSave() {
        deepLink("thelpy://rating").use {
            await(heading("Co było dziś obecne?"))
            await(hasText(ENDED, substring = true))
            click(hasText("Spokój") and hasClickAction())
            composeRule.onNode(hasText("Dalej") and hasClickAction()).assertIsNotEnabled()
        }
        runBlocking { assertNull(ratingRepository.observeRating(clock.today()).first()) }
    }

    @Test
    fun aMomentLinkOpensTheMomentReadOnly() {
        val moment = runBlocking { momentRepository.markNow() }
        deepLink("thelpy://moment/${moment.id}").use {
            await(heading("Opis momentu"))
            await(hasText(ENDED, substring = true))
            await(hasText("Wróć") and hasClickAction())
            composeRule.onAllNodes(hasText("Zapisz")).assertCountEquals(0)
            composeRule.onAllNodes(hasText("Weź na sesję")).assertCountEquals(0)
        }
        runBlocking {
            assertEquals(
                MomentStatus.TO_DESCRIBE,
                momentRepository.moments
                    .first()
                    .single()
                    .status,
            )
        }
    }

    private fun launch(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(Intent(ApplicationProvider.getApplicationContext<Context>(), MainActivity::class.java))

    private fun deepLink(uri: String): ActivityScenario<MainActivity> =
        ActivityScenario.launch(
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(uri),
                ApplicationProvider.getApplicationContext<Context>(),
                MainActivity::class.java,
            ),
        )

    private fun heading(text: String): SemanticsMatcher = hasText(text) and isHeading()

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        val node = composeRule.onNode(matcher)
        val scrollable = composeRule.onAllNodes(matcher and hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes()
        if (scrollable.isNotEmpty()) node.performScrollTo()
        node.performClick()
    }

    private fun await(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val ENDED = "Terapia została zakończona"
    }
}
