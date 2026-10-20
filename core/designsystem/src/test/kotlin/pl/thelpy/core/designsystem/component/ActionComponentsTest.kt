package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Semantics and touch targets of the T-013 components (C01, C02, C03, C04, C14, C24). */
@RunWith(AndroidJUnit4::class)
class ActionComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buttonHasRoleClicksAndKeepsTouchTargetWhenSmall() {
        var clicks = 0
        composeRule.setContent {
            ThelpyTheme {
                Column {
                    ThelpyButton(text = "Dalej", onClick = { clicks++ })
                    ThelpyButton(text = "Mały", onClick = {}, size = ThelpyButtonSize.Small)
                    ThelpyButton(text = "Wyłączony", onClick = { clicks++ }, enabled = false)
                }
            }
        }
        composeRule
            .onNode(hasText("Dalej") and hasRole(Role.Button))
            .assertIsEnabled()
            .assertTouchTargetAtLeast()
            .performClick()
        composeRule.onNodeWithText("Mały").assert(hasRole(Role.Button)).assertTouchTargetAtLeast()
        composeRule.onNodeWithText("Wyłączony").assertIsNotEnabled().performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun loadingButtonIgnoresClicksAndAnnouncesLoading() {
        var clicks = 0
        composeRule.setContent {
            ThelpyTheme { ThelpyButton(text = "Połącz", onClick = { clicks++ }, loading = true) }
        }
        composeRule
            .onNodeWithText("Połącz")
            .assertIsNotEnabled()
            .assert(hasStateDescription("Trwa ładowanie"))
            .performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun everyButtonVariantHasButtonRole() {
        composeRule.setContent {
            ThelpyTheme {
                Column {
                    ThelpyButtonVariant.entries.forEach { ThelpyButton(text = it.name, onClick = {}, variant = it) }
                }
            }
        }
        ThelpyButtonVariant.entries.forEach { variant ->
            composeRule.onNodeWithText(variant.name).assert(hasRole(Role.Button)).assertTouchTargetAtLeast()
        }
    }

    @Test
    fun helpButtonIsLabelledInBothForms() {
        var clicks = 0
        composeRule.setContent {
            ThelpyTheme {
                Column {
                    HelpButton(onClick = { clicks++ })
                    HelpButton(onClick = { clicks++ }, compact = true)
                }
            }
        }
        composeRule
            .onNodeWithText("Pomoc")
            .assert(hasRole(Role.Button))
            .assertTouchTargetAtLeast()
            .performClick()
        composeRule
            .onNodeWithContentDescription("Pomoc")
            .assert(hasRole(Role.Button))
            .assertTouchTargetAtLeast()
            .performClick()
        assertEquals(2, clicks)
    }

    @Test
    fun topBarIconButtonsHaveDescriptionsAndTitleIsHeading() {
        var back = 0
        var help = 0
        var profile = 0
        composeRule.setContent {
            ThelpyTheme {
                ThelpyTopBar(
                    title = "Historia",
                    onBack = { back++ },
                    onHelp = { help++ },
                    onProfile = { profile++ },
                    windowInsets = WindowInsets(0),
                )
            }
        }
        composeRule.onNode(hasText("Historia") and isHeading()).assertExists()
        composeRule
            .onNodeWithContentDescription("Wróć")
            .assert(hasRole(Role.Button))
            .assertTouchTargetAtLeast()
            .performClick()
        composeRule
            .onNodeWithContentDescription("Profil i prywatność")
            .assert(hasRole(Role.Button))
            .assertTouchTargetAtLeast()
            .performClick()
        composeRule.onNodeWithText("Pomoc").assertTouchTargetAtLeast().performClick()
        assertEquals(listOf(1, 1, 1), listOf(back, help, profile))
    }

    @Test
    fun topBarHidesActionsWhenAsked() {
        composeRule.setContent {
            ThelpyTheme {
                ThelpyTopBar(
                    title = "Pomoc w kryzysie",
                    large = true,
                    showHelp = false,
                    showProfile = false,
                    windowInsets = WindowInsets(0),
                )
            }
        }
        composeRule.onNode(hasText("Pomoc w kryzysie") and isHeading()).assertExists()
        composeRule.onAllNodesWithText("Pomoc").assertCountEquals(0)
        composeRule.onNode(hasContentDescription("Profil i prywatność")).assertDoesNotExist()
        composeRule.onNode(hasContentDescription("Wróć")).assertDoesNotExist()
    }

    @Test
    fun bottomBarTabsAreSelectableTabs() {
        val items =
            listOf(
                NavItem("today", "Dziś", ThelpyIcons.Today),
                NavItem("notes", "Notes", ThelpyIcons.Notes),
                NavItem("therapy", "Terapia", ThelpyIcons.Therapy),
            )
        composeRule.setContent {
            var selected by remember { mutableStateOf("today") }
            ThelpyTheme {
                ThelpyBottomBar(
                    items = items,
                    selected = selected,
                    onSelect = { selected = it.id },
                    windowInsets = WindowInsets(0),
                )
            }
        }
        composeRule
            .onNodeWithText("Dziś")
            .assert(hasRole(Role.Tab))
            .assertIsSelected()
            .assertTouchTargetAtLeast()
        composeRule.onNodeWithText("Terapia").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("Terapia").assertIsSelected()
        composeRule.onNodeWithText("Dziś").assertIsNotSelected()
    }

    @Test
    fun takeToSessionTogglesWithCheckboxSemantics() {
        composeRule.setContent {
            var added by remember { mutableStateOf(false) }
            ThelpyTheme { TakeToSessionButton(added = added, onToggle = { added = it }) }
        }
        composeRule
            .onNodeWithText("Weź na sesję")
            .assert(hasRole(Role.Checkbox))
            .assertIsOff()
            .assertTouchTargetAtLeast()
            .performClick()
        composeRule.onNodeWithText("Dodano do sesji").assertIsOn().assertTouchTargetAtLeast()
    }

    @Test
    fun stepDotsDescribeTheStep() {
        composeRule.setContent { ThelpyTheme { StepDots(count = 2, current = 1) } }
        composeRule.onNodeWithContentDescription("Krok 2 z 2").assertExists()
    }
}
