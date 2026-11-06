package pl.thelpy.core.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Behaviour and semantics of the T-014 components (C06, C07, C08, C13, C19, C20). */
@RunWith(AndroidJUnit4::class)
class InputComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun togglingChipsUpdatesTheCount() {
        composeRule.setContent {
            var selected by remember { mutableStateOf(emptySet<String>()) }
            ThelpyTheme {
                EmotionGroup(
                    sections = SampleFeelingSections,
                    selected = selected,
                    onToggle = { label -> selected = if (label in selected) selected - label else selected + label },
                )
            }
        }
        composeRule.onNodeWithText("Wybrano: 0").assertExists()
        composeRule
            .onNodeWithText("Spokój")
            .assert(hasRole(Role.Checkbox))
            .assertIsOff()
            .performClick()
        composeRule.onNodeWithText("Spokój").assertIsOn()
        composeRule.onNodeWithText("Wybrano: 1").assertExists()
        composeRule.onNodeWithText("Lęk").performClick()
        composeRule.onNodeWithText("Wybrano: 2").assertExists()
        composeRule.onNodeWithText("Spokój").performClick()
        composeRule.onNodeWithText("Spokój").assertIsOff()
        composeRule.onNodeWithText("Wybrano: 1").assertExists()
    }

    @Test
    fun wrapLayoutShowsEveryFeelingAndCounts() {
        composeRule.setContent {
            var selected by remember { mutableStateOf(setOf("Ulga")) }
            ThelpyTheme {
                EmotionGroup(
                    sections = SampleFeelingSections,
                    selected = selected,
                    onToggle = { label -> selected = if (label in selected) selected - label else selected + label },
                    layout = EmotionGroupLayout.Wrap,
                )
            }
        }
        SampleFeelingSections.flatMap { it.rows.flatten() }.forEach { composeRule.onNodeWithText(it).assertExists() }
        // D-095: one heading per section.
        composeRule.onNode(hasText("Przyjemne") and isHeading()).assertExists()
        composeRule.onNode(hasText("Trudne") and isHeading()).assertExists()
        composeRule.onNodeWithText("Wybrano: 1").assertExists()
        composeRule.onNodeWithText("Wstyd").performClick()
        composeRule.onNodeWithText("Wybrano: 2").assertExists()
    }

    @Test
    fun chipHasTouchTargetAndDisabledChipIgnoresClicks() {
        var clicks = 0
        composeRule.setContent {
            ThelpyTheme {
                androidx.compose.foundation.layout.Column {
                    EmotionChip(label = "Ulga", selected = false, onClick = { clicks++ })
                    EmotionChip(label = "Wstyd", selected = false, onClick = { clicks++ }, enabled = false)
                }
            }
        }
        composeRule
            .onNodeWithText("Ulga")
            .assertIsEnabled()
            .assertTouchTargetAtLeast()
            .performClick()
        composeRule.onNodeWithText("Wstyd").assertIsNotEnabled().performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun faceScaleExposesRadioSemanticsWithLabels() {
        val labels = listOf("Bardzo trudny", "Trudny", "Różnie", "Dość dobry", "Dobry")
        var value: Int? = null
        composeRule.setContent {
            var current by remember { mutableStateOf<Int?>(null) }
            ThelpyTheme {
                FaceScale(
                    value = current,
                    onSelect = {
                        current = it
                        value = it
                    },
                )
            }
        }
        composeRule.onAllNodes(hasRole(Role.RadioButton)).assertCountEquals(5)
        labels.forEach { label ->
            composeRule
                .onNodeWithContentDescription(label)
                .assert(hasRole(Role.RadioButton))
                .assertIsNotSelected()
                .assertTouchTargetAtLeast()
        }
        composeRule.onNodeWithContentDescription("Dość dobry").performClick()
        assertEquals(4, value)
        composeRule.onNodeWithContentDescription("Dość dobry").assertIsSelected()
        composeRule.onNodeWithContentDescription("Trudny").assertIsNotSelected()
        // Caption repeats the chosen label.
        composeRule.onAllNodesWithText("Dość dobry").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("Bardzo trudny").performClick()
        assertEquals(1, value)
        composeRule.onNodeWithContentDescription("Bardzo trudny").assertIsSelected()
        composeRule.onNodeWithContentDescription("Dość dobry").assertIsNotSelected()
    }

    @Test
    fun smallFaceScaleKeepsTouchTargets() {
        composeRule.setContent { ThelpyTheme { FaceScale(value = 3, onSelect = {}, small = true) } }
        composeRule.onAllNodes(hasRole(Role.RadioButton)).assertCountEquals(5)
        composeRule.onNodeWithContentDescription("Różnie").assertIsSelected().assertTouchTargetAtLeast()
    }

    @Test
    fun sanitizeCodeUppercasesAndKeepsSixAlphanumerics() {
        assertEquals("AB1C2D", sanitizeCode("ab1-c2d3x"))
        assertEquals("K7Q2MX", sanitizeCode(" k7q 2mx "))
        assertEquals("ZZOLC", sanitizeCode("zółć zolc"))
        assertEquals("", sanitizeCode("ąę!?"))
        assertEquals(CODE_LENGTH, sanitizeCode("1234567890").length)
    }

    @Test
    fun codeInputUppercasesAndLimitsToSixAlphanumerics() {
        var latest = ""
        composeRule.setContent {
            var code by remember { mutableStateOf("") }
            ThelpyTheme {
                CodeInput(
                    value = code,
                    onValueChange = {
                        code = it
                        latest = it
                    },
                )
            }
        }
        val field = composeRule.onNode(hasSetTextAction() and hasContentDescription("Kod od terapeuty, 6 znaków"))
        field.performTextInput("ab1-c")
        assertEquals("AB1C", latest)
        field.performTextInput("2d3x9")
        assertEquals("AB1C2D", latest)
        field.performTextReplacement("k7 q2mx!zz")
        assertEquals("K7Q2MX", latest)
        "K7Q2MX".forEach { composeRule.onAllNodesWithText(it.toString()).assertCountEquals(1) }
    }

    @Test
    fun codeInputShowsErrorMessagesAsText() {
        var state by mutableStateOf(CodeInputState.Error)
        composeRule.setContent {
            ThelpyTheme { CodeInput(value = "K7Q2MX", onValueChange = {}, state = state) }
        }
        val message = "Ten kod nie działa. Sprawdź go z terapeutą."
        composeRule.onNodeWithText(message).assertExists()
        composeRule
            .onNode(hasSetTextAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, message))
        state = CodeInputState.Expired
        composeRule.onNodeWithText("Kod wygasł. Poproś o nowy na sesji.").assertExists()
        state = CodeInputState.Filled
        composeRule.onNodeWithText(message).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
    }

    @Test
    fun codeInputOffersQrScanWhenGiven() {
        var scans = 0
        composeRule.setContent {
            ThelpyTheme { CodeInput(value = "", onValueChange = {}, onScanQr = { scans++ }) }
        }
        composeRule.onNodeWithText("Skanuj kod QR").assert(hasRole(Role.Button)).performClick()
        assertEquals(1, scans)
    }

    @Test
    fun toggleRowTogglesAndLockedRowExplainsWhy() {
        var checked: Boolean? = null
        composeRule.setContent {
            var on by remember { mutableStateOf(false) }
            ThelpyTheme {
                androidx.compose.foundation.layout.Column {
                    ToggleRow(
                        title = "Powiadomienia",
                        checked = on,
                        onCheckedChange = {
                            on = it
                            checked = it
                        },
                    )
                    ToggleRow(title = "Momenty", checked = true, onCheckedChange = { checked = false }, locked = true)
                }
            }
        }
        composeRule
            .onNodeWithText("Powiadomienia")
            .assert(hasRole(Role.Switch))
            .assertIsOff()
            .assertTouchTargetAtLeast()
            .performClick()
            .assertIsOn()
        assertEquals(true, checked)
        checked = null
        composeRule
            .onNodeWithText("Momenty", substring = true)
            .assertIsNotEnabled()
            .assertIsOn()
            .performClick()
        assertNull(checked)
        composeRule.onNodeWithText("Ustawia terapeuta", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun noteSectionLimitsTextAndTagsCustomSections() {
        var latest = ""
        composeRule.setContent {
            var text by remember { mutableStateOf("") }
            ThelpyTheme {
                NoteSection(
                    title = "Sen w tym tygodniu",
                    text = text,
                    onTextChange = {
                        text = it
                        latest = it
                    },
                    custom = true,
                    limit = 5,
                    items = listOf(NoteItem("m1", "Moment z 14:20")),
                )
            }
        }
        composeRule.onNodeWithText("Od terapeuty").assertExists()
        composeRule.onNodeWithText("Moment z 14:20").assertExists()
        composeRule.onNodeWithText("0 / 5").assertExists()
        composeRule
            .onNode(hasSetTextAction() and hasContentDescription("Sen w tym tygodniu"))
            .performTextInput("Krótko")
        assertEquals("Krótk", latest)
        composeRule.onNodeWithText("5 / 5").assertExists()
    }
}
