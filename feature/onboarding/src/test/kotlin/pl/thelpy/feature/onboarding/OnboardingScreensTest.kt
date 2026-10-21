package pl.thelpy.feature.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSessionRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.feature.onboarding.beforeyoustart.BeforeYouStartScreenRoute
import pl.thelpy.feature.onboarding.link.LinkScreenRoute
import pl.thelpy.feature.onboarding.link.LinkViewModel
import pl.thelpy.feature.onboarding.linked.LINKED_WIDGET_ROW_TAG
import pl.thelpy.feature.onboarding.linked.LinkedScreenRoute
import pl.thelpy.feature.onboarding.linked.LinkedViewModel

/** T-031 Compose UI tests on the JVM: P02 gating, P03 → P05 with persona P-27 (fakes; the app test uses the mock). */
@RunWith(AndroidJUnit4::class)
internal class OnboardingScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
    private val codeField = hasContentDescription("Kod od terapeuty, 6 znaków")

    @Test
    fun beforeYouStartNeedsUnderstood() {
        var nextClicks = 0
        composeRule.setContent {
            ThelpyTheme { BeforeYouStartScreenRoute(onBack = {}, onOpenHelp = {}, onNext = { nextClicks++ }) }
        }
        val next = composeRule.onNode(hasText("Dalej") and hasClickAction())

        next.assertIsNotEnabled()
        composeRule
            .onNode(checkbox)
            .assertIsOff()
            .performScrollTo()
            .performClick()

        composeRule.onNode(checkbox).assertIsOn()
        next.assertIsEnabled().performClick()
        assertEquals(1, nextClicks)
    }

    @Test
    fun beforeYouStartOpensHelp() {
        var helpClicks = 0
        composeRule.setContent {
            ThelpyTheme { BeforeYouStartScreenRoute(onBack = {}, onOpenHelp = { helpClicks++ }, onNext = {}) }
        }

        composeRule.onNodeWithText("Zobacz numery pomocy").performScrollTo().performClick()

        assertEquals(1, helpClicks)
    }

    @Test
    fun invalidCodeIsExplained() {
        val linkViewModel = LinkViewModel(FakeSessionRepository(), SavedStateHandle())
        composeRule.setContent {
            ThelpyTheme { LinkScreenRoute(onBack = {}, onScanQr = {}, onLink = {}, viewModel = linkViewModel) }
        }
        val connect = composeRule.onNode(hasText("Połącz") and hasClickAction())

        connect.assertIsNotEnabled()
        composeRule.onNode(codeField).performTextInput("abc123")
        connect.assertIsEnabled().performClick()

        composeRule.onNodeWithText("Ten kod nie działa. Sprawdź go z terapeutą.").assertIsDisplayed()
    }

    @Test
    fun enteringPersonaCodeShowsTherapistAndFourWidgets() {
        val session = FakeSessionRepository()
        // The unknown type is enabled on the server too (SPEC §9.2 "MEDITATION_V2"): it must not be listed.
        val config =
            FakeConfigRepository(initial = null).apply {
                remoteConfig = TestData.config.copy(widgets = TestData.config.widgets + WidgetType.UNKNOWN)
            }
        val linkViewModel = LinkViewModel(session, SavedStateHandle())
        composeRule.setContent {
            ThelpyTheme {
                var linked by remember { mutableStateOf(false) }
                if (linked) {
                    LinkedScreenRoute(onNext = {}, viewModel = remember { LinkedViewModel(config) })
                } else {
                    LinkScreenRoute(onBack = {}, onScanQr = {}, onLink = { linked = true }, viewModel = linkViewModel)
                }
            }
        }

        composeRule.onNode(codeField).performTextInput("K7M4QX")
        composeRule.onNode(hasText("Połącz") and hasClickAction()).performClick()

        composeRule.onNodeWithText("Połączono z: Marta Wiśniewska").assertIsDisplayed()
        composeRule.onAllNodesWithTag(LINKED_WIDGET_ROW_TAG).assertCountEquals(4)
        listOf("Momenty", "Ocena dnia", "Zadania domowe", "Notes").forEach { title ->
            composeRule.onNodeWithText(title).assertExists()
        }
        assertEquals(listOf("K7M4QX"), session.linkCalls.calls)
    }

    /** T-080: P04 hands a scanned code to P03, which links it right away and clears the hand-over. */
    @Test
    fun scannedCodeLinksWithoutTyping() {
        val session = FakeSessionRepository()
        val linkViewModel = LinkViewModel(session, SavedStateHandle())
        var consumed = 0
        var linked = 0
        composeRule.setContent {
            ThelpyTheme {
                var scannedCode by remember { mutableStateOf<String?>("K7M4QX") }
                LinkScreenRoute(
                    onBack = {},
                    onScanQr = {},
                    onLink = { linked++ },
                    scannedCode = scannedCode,
                    onScannedCodeClear = {
                        consumed++
                        scannedCode = null
                    },
                    viewModel = linkViewModel,
                )
            }
        }

        composeRule.runOnIdle {
            assertEquals(listOf("K7M4QX"), session.linkCalls.calls)
            assertEquals(1, linked)
            assertEquals(1, consumed)
        }
    }
}
