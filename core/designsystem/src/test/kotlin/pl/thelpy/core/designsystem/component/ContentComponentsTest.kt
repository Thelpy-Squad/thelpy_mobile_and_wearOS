package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Touch bounds (layout bounds plus Material's minimum interactive size) are at least 48 × 48 dp. */
private fun SemanticsNodeInteraction.assertTouchTargetAtLeast48dp(): SemanticsNodeInteraction {
    val node = fetchSemanticsNode()
    val minPx = with(node.layoutInfo.density) { 48.dp.toPx() }
    val bounds = node.touchBoundsInRoot
    assertTrue(
        "touch target ${bounds.width} x ${bounds.height} px < 48 dp",
        bounds.width >= minPx && bounds.height >= minPx,
    )
    return this
}

/** T-015 behaviour: callbacks, semantics and touch targets of the content components. */
@RunWith(AndroidJUnit4::class)
class ContentComponentsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun widgetCard_actionCallsOnAction_andDoneSaysSoInText() {
        var actions = 0
        composeRule.setContent {
            ThelpyTheme {
                WidgetCard(
                    icon = ThelpyIcons.Check,
                    title = "Samopoczucie",
                    state = WidgetCardState.Done,
                    actionLabel = "Historia",
                    onAction = { actions++ },
                )
            }
        }
        composeRule.onNodeWithText("Zrobione").assertIsDisplayed()
        composeRule.onNodeWithText("Historia").assertTouchTargetAtLeast48dp().performClick()
        assertEquals(1, actions)
    }

    @Test
    fun sessionCard_statesUseSpecCopy() {
        composeRule.setContent {
            ThelpyTheme {
                SessionCard(
                    dateLabel = "czwartek, 5 marca",
                    timeLabel = "17:00",
                    relativeLabel = "dziś",
                    viewStatus = SessionViewStatus.Today,
                    therapistName = "Marta Wiśniewska",
                )
            }
        }
        composeRule.onNodeWithText("czwartek, 5 marca · 17:00").assertIsDisplayed()
        composeRule.onNodeWithText("Marta Wiśniewska widzi dziś widok sesji").assertIsDisplayed()
    }

    @Test
    fun sessionCard_locked() {
        composeRule.setContent {
            ThelpyTheme {
                SessionCard(
                    dateLabel = "czwartek, 5 marca",
                    timeLabel = "17:00",
                    relativeLabel = "za 3 dni",
                    viewStatus = SessionViewStatus.Locked,
                    therapistName = "Marta Wiśniewska",
                )
            }
        }
        composeRule.onNodeWithText("Widok sesji odblokuje się w dniu sesji").assertIsDisplayed()
    }

    @Test
    fun momentCard_clickOpens_statusIsText_chartIsDescribed() {
        var clicks = 0
        composeRule.setContent {
            ThelpyTheme {
                MomentCard(
                    time = "08:47",
                    source = MomentCardSource.Watch,
                    status = MomentCardStatus.ToDescribe,
                    series = SampleTensionSeries,
                    onClick = { clicks++ },
                )
            }
        }
        composeRule.onNodeWithText("Do opisu", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Zegarek", useUnmergedTree = true).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription("Napięcie ciała w ciągu 30 minut wokół momentu z 08:47", substring = true)
            .assertExists()
        composeRule.onNodeWithText("08:47").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun taskItem_toggleIsACheckboxWith48dpTarget() {
        var toggles = 0
        var opens = 0
        composeRule.setContent {
            ThelpyTheme {
                TaskItem(
                    title = "Oddech 4-7-8",
                    recurrenceLabel = "Codziennie",
                    reminderLabel = "21:00",
                    state = TaskItemState.Todo,
                    onToggle = { toggles++ },
                    onOpen = { opens++ },
                )
            }
        }
        val toggle =
            composeRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and
                    SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off),
            )
        toggle.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).assertTouchTargetAtLeast48dp()
        toggle.performClick()
        assertEquals(1, toggles)
        assertEquals(0, opens)
        composeRule.onNodeWithText("Codziennie · 21:00").performClick()
        assertEquals(1, opens)
    }

    @Test
    fun taskItem_doneIsChecked_waitingSaysCzeka() {
        composeRule.setContent {
            ThelpyTheme {
                Column {
                    TaskItem(title = "A", recurrenceLabel = "Codziennie", state = TaskItemState.Done, onToggle = {})
                    TaskItem(title = "B", recurrenceLabel = "Do czwartku", state = TaskItemState.Waiting, onToggle = {})
                }
            }
        }
        composeRule
            .onNode(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
            .assertExists()
        composeRule.onNodeWithText("Czeka").assertIsDisplayed()
    }

    @Test
    fun helplineRow_callButtonIs56dpAndNamesTheNumber() {
        var calls = 0
        var chats = 0
        composeRule.setContent {
            ThelpyTheme {
                HelplineRow(
                    name = "Kryzysowy Telefon Zaufania dla dorosłych",
                    number = "116 123",
                    chatLabel = "116sos.pl",
                    onCall = { calls++ },
                    onChat = { chats++ },
                )
            }
        }
        composeRule
            .onNodeWithContentDescription("Zadzwoń pod numer 116 123")
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        composeRule.onNodeWithText("Czat: 116sos.pl").assertTouchTargetAtLeast48dp().performClick()
        assertEquals(1, calls)
        assertEquals(1, chats)
    }

    @Test
    fun helplineRow_isOneHeadingStop_buttonsStaySeparateLabelledActions() {
        composeRule.setContent {
            ThelpyTheme {
                HelplineRow(
                    name = "Kryzysowy Telefon Zaufania dla dorosłych",
                    number = "116 123",
                    availability = "Bezpłatny i anonimowy",
                    chatLabel = "116sos.pl",
                    onCall = {},
                )
            }
        }
        // One merged stop, read in order: name, number, availability; it is the row's only heading.
        val info = composeRule.onNode(hasText("116 123") and isHeading())
        assertEquals(
            listOf("Kryzysowy Telefon Zaufania dla dorosłych", "116 123", "Bezpłatny i anonimowy"),
            info.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text },
        )
        info.assert(hasClickAction().not())
        composeRule.onAllNodes(isHeading()).assertCountEquals(1)
        composeRule.onAllNodesWithText("116 123").assertCountEquals(1)
        composeRule.onAllNodesWithText("Bezpłatny i anonimowy").assertCountEquals(1)

        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        composeRule
            .onNodeWithContentDescription("Zadzwoń pod numer 116 123")
            .assert(button)
            .assertHasClickAction()
            .assert(isHeading().not())
            .assertTouchTargetAtLeast48dp()
        composeRule
            .onNode(hasText("Czat: 116sos.pl") and button)
            .assertHasClickAction()
            .assert(isHeading().not())
            .assertTouchTargetAtLeast48dp()
    }

    @Test
    fun helplineRow_withoutAvailability_readsNameAndNumber() {
        composeRule.setContent {
            ThelpyTheme { HelplineRow(name = "Numer alarmowy", number = "112", emphasized = true, onCall = {}) }
        }
        assertEquals(
            listOf("Numer alarmowy", "112"),
            composeRule
                .onNode(hasText("Numer alarmowy") and isHeading())
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .map { it.text },
        )
        composeRule.onNodeWithContentDescription("Zadzwoń pod numer 112").assertHasClickAction()
    }

    @Test
    fun emptyState_actionCallsOnAction() {
        var actions = 0
        composeRule.setContent {
            ThelpyTheme {
                EmptyState(
                    title = "Nic tu jeszcze nie ma",
                    actionLabel = "Wróć do Dziś",
                    onAction = { actions++ },
                )
            }
        }
        composeRule.onNodeWithText("Nic tu jeszcze nie ma").assertIsDisplayed()
        composeRule.onNodeWithText("Wróć do Dziś").performClick()
        assertEquals(1, actions)
    }

    @Test
    fun snackbarHost_showsMessageAndPerformsAction() {
        val hostState = SnackbarHostState()
        var result: SnackbarResult? = null
        lateinit var scope: CoroutineScope
        composeRule.setContent {
            scope = rememberCoroutineScope()
            ThelpyTheme { ThelpySnackbarHost(hostState = hostState) }
        }
        composeRule.runOnIdle {
            scope.launch { result = hostState.showSnackbar("Zapisano moment z 14:32", actionLabel = "Opisz") }
        }
        composeRule.onNodeWithText("Zapisano moment z 14:32").assertIsDisplayed()
        composeRule.onNodeWithText("Opisz").performClick()
        composeRule.waitForIdle()
        assertEquals(SnackbarResult.ActionPerformed, result)
    }

    @Test
    fun bottomSheet_showsTitleContentAndActions() {
        var actions = 0
        composeRule.setContent {
            ThelpyTheme {
                ThelpyBottomSheet(
                    onDismissRequest = {},
                    title = "Dziś sesja o 17:00",
                    subtitle = "Co zrobić z notesem?",
                    actions = {
                        ThelpyButton(text = "Otworzę na sesji", onClick = {
                            actions++
                        }, variant = ThelpyButtonVariant.Tonal, fullWidth = true)
                    },
                ) {
                    ThelpyBanner(text = "Tylko dla Ciebie", tone = BannerTone.Privacy)
                }
            }
        }
        composeRule.onNodeWithText("Dziś sesja o 17:00").assertIsDisplayed()
        composeRule.onNodeWithText("Tylko dla Ciebie").assertIsDisplayed()
        composeRule.onNodeWithText("Otworzę na sesji").performClick()
        assertEquals(1, actions)
    }
}
