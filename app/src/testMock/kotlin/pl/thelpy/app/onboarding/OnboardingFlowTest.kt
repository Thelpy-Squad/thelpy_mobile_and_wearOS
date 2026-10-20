package pl.thelpy.app.onboarding

import android.content.Intent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.MainActivity

/**
 * T-031 acceptance on the real app with the mock backend (persona P-27): entering `K7M4QX` leads to P05 with
 * "Marta Wiśniewska" and the 4 pilot widgets; the enabled unknown type `MEDITATION_V2` of the fixture is not shown.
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

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun personaCodeLinksAndShowsTherapistWithFourWidgets() {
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
