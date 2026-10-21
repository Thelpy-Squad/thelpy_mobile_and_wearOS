package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** T-081: TalkBack semantics and large-text behaviour added in the accessibility pass. */
@RunWith(AndroidJUnit4::class)
class A11yPassTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val politeLiveRegion = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun codeInput_errorMessageIsAnnounced() {
        composeRule.setContent {
            ThelpyTheme { CodeInput(value = "K7Q2MX", onValueChange = {}, state = CodeInputState.Expired) }
        }
        composeRule.onNodeWithText("Kod wygasł. Poproś o nowy na sesji.").assert(politeLiveRegion)
    }

    @Test
    fun sheetTitle_andEmptyStateTitle_areHeadings() {
        composeRule.setContent {
            ThelpyTheme {
                ThelpyBottomSheetContent(title = "Dziś sesja o 17:00") {
                    EmptyState(title = "Nic tu jeszcze nie ma", body = "Zadania od terapeuty pojawią się tutaj.")
                }
            }
        }
        composeRule.onNodeWithText("Dziś sesja o 17:00").assert(isHeading())
        composeRule.onNodeWithText("Nic tu jeszcze nie ma").assert(isHeading())
    }

    @Test
    fun sessionCard_isReadAsOneItem() {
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
        composeRule
            .onNode(
                hasText("Marta Wiśniewska") and
                    hasText("za 3 dni") and
                    hasText("Widok sesji odblokuje się w dniu sesji"),
            ).assertExists()
    }

    @Test
    fun widgetCard_headerIsOneHeading_actionStaysSeparate() {
        composeRule.setContent {
            ThelpyTheme {
                WidgetCard(
                    icon = ThelpyIcons.Learning,
                    title = "Samopoczucie",
                    meta = "Jeszcze bez oceny na dziś",
                    state = WidgetCardState.Empty,
                    actionLabel = "Oceń dzień",
                )
            }
        }
        composeRule
            .onNode(hasText("Samopoczucie") and hasText("Jeszcze bez oceny na dziś") and isHeading())
            .assertExists()
        composeRule.onNode(hasText("Oceń dzień") and hasClickAction()).assertExists()
    }

    @Test
    fun banner_titleAndTextAreOneItem() {
        composeRule.setContent {
            ThelpyTheme {
                ThelpyBanner(title = "Pierwszy tydzień", text = "Oznaczaj momenty ręcznie.", tone = BannerTone.Learning)
            }
        }
        composeRule.onNode(hasText("Pierwszy tydzień") and hasText("Oznaczaj momenty ręcznie.")).assertExists()
    }

    @Test
    fun taskItem_toggleCanBeDisabledForReadOnly() {
        composeRule.setContent {
            ThelpyTheme {
                TaskItem(
                    title = "Oddech 4-7-8",
                    recurrenceLabel = "Codziennie",
                    state = TaskItemState.Todo,
                    onToggle = {},
                    toggleEnabled = false,
                )
            }
        }
        composeRule.onNodeWithContentDescription("Oddech 4-7-8").assertIsNotEnabled()
    }

    @Test
    fun taskItem_toggleEnabledByDefault() {
        composeRule.setContent {
            ThelpyTheme {
                TaskItem(
                    title = "Oddech 4-7-8",
                    recurrenceLabel = "Codziennie",
                    state = TaskItemState.Todo,
                    onToggle = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Oddech 4-7-8").assertIsEnabled()
    }

    @Test
    fun bottomBar_fiveTabsAtDoubleFontScale_keepLabelsOnOneLine() {
        val items =
            listOf(
                NavItem("today", "Dziś", ThelpyIcons.Today),
                NavItem("notes", "Notes", ThelpyIcons.Notes),
                NavItem("therapy", "Terapia", ThelpyIcons.Therapy),
                NavItem("insight", "Wgląd", ThelpyIcons.Learning),
                NavItem("exercises", "Ćwiczenia", ThelpyIcons.Moment),
            )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                ThelpyTheme {
                    ThelpyBottomBar(items = items, selected = "notes", onSelect = {}, windowInsets = WindowInsets(0))
                }
            }
        }
        items.forEach { item ->
            // The tab merges its label; TalkBack still reads the full text.
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule
                .onNodeWithText(item.label, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)
            assertEquals("${item.label} wraps", 1, layouts.single().lineCount)
        }
    }

    @Test
    fun topBar_helpWithoutProfile_keepsScreenMargin() {
        composeRule.setContent {
            ThelpyTheme {
                ThelpyTopBar(
                    title = "Profil i prywatność",
                    onBack = {},
                    showProfile = false,
                    windowInsets = WindowInsets(0),
                    modifier = Modifier.testTag(TOP_BAR),
                )
            }
        }
        val bar = composeRule.onNodeWithTag(TOP_BAR).fetchSemanticsNode().boundsInRoot
        val help = composeRule.onNode(hasText("Pomoc") and hasClickAction()).fetchSemanticsNode()
        val margin = with(help.layoutInfo.density) { (bar.right - help.boundsInRoot.right).toDp() }
        assertTrue("help pill is $margin from the edge", margin >= 16.dp)
    }

    private companion object {
        const val TOP_BAR = "top_bar"
    }
}
