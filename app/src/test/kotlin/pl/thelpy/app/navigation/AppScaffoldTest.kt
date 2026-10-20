package pl.thelpy.app.navigation

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.WidgetType

/** T-030: the bottom bar is driven by the tabs from config and only shown on tab roots. */
@Config(application = Application::class)
@RunWith(AndroidJUnit4::class)
internal class AppScaffoldTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun setScaffold(
        tabs: List<TopLevelTab>,
        selected: TopLevelTab?,
        onSelect: (TopLevelTab) -> Unit = {},
    ) {
        composeRule.setContent {
            ThelpyTheme {
                AppScaffold(tabs = tabs, selected = selected, onSelect = onSelect) {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
    }

    @Test
    fun allTabsAreShownAndSelectable() {
        val selected = mutableListOf<TopLevelTab>()
        setScaffold(TopLevelTab.entries, TopLevelTab.TODAY, onSelect = selected::add)

        composeRule.onAllNodes(tabRole).assertCountEquals(3)
        composeRule.onNodeWithText("Dziś").assertIsSelected()
        composeRule.onNodeWithText("Terapia").performClick()
        assertEquals(listOf(TopLevelTab.THERAPY), selected)
    }

    @Test
    fun withoutHomeworkTherapyTabIsHidden() {
        setScaffold(topLevelTabsFor(setOf(WidgetType.NOTES)), TopLevelTab.TODAY)

        composeRule.onAllNodes(tabRole).assertCountEquals(2)
        composeRule.onAllNodesWithText("Terapia").assertCountEquals(0)
    }

    @Test
    fun singleTabHidesTheBar() {
        setScaffold(listOf(TopLevelTab.TODAY), TopLevelTab.TODAY)

        composeRule.onAllNodes(tabRole).assertCountEquals(0)
    }

    @Test
    fun barIsHiddenOutsideTabRoots() {
        setScaffold(TopLevelTab.entries, selected = null)

        composeRule.onAllNodes(tabRole).assertCountEquals(0)
    }
}
