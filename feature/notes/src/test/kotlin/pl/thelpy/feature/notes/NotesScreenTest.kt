package pl.thelpy.feature.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** P24 rendering and events: the custom section's "Od terapeuty" tag, typing, sub-tabs, privacy banner. */
@RunWith(AndroidJUnit4::class)
class NotesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<NotesEvent>()

    private fun show(state: NotesUiState) {
        composeRule.setContent {
            ThelpyTheme {
                NotesScreen(
                    state = state,
                    onEvent = { events += it },
                    onOpenHelp = {},
                    onOpenProfile = {},
                    onOpenArchivedCycle = {},
                    onOpenSessionPreview = {},
                    momentsContent = { modifier -> Box(modifier) { Text("Lista momentów") } },
                )
            }
        }
    }

    @Test
    fun customSection_isTaggedFromTherapist_defaultOnesAreNot() {
        show(NotesPreviewData.empty)

        composeRule.onNodeWithText("Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.").assertExists()
        composeRule.onNodeWithText("Jak poszło ćwiczenie oddechu").performScrollTo()
        composeRule.onAllNodes(hasText("Od terapeuty")).fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test
    fun typingInASection_sendsTheKeyTitleAndText() {
        show(NotesPreviewData.empty)

        composeRule.onNodeWithContentDescription("Co się wydarzyło w tym tygodniu").performTextInput("Dużo pracy")

        assertEquals(
            NotesEvent.SectionChanged("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy"),
            events.filterIsInstance<NotesEvent.SectionChanged>().last(),
        )
    }

    @Test
    fun takeToSessionItems_showLocalMomentDetails() {
        show(NotesPreviewData.withItems)

        composeRule.onNodeWithText("Moment z 24 lutego, 09:12 · Telefon od szefa").performScrollTo().assertExists()
        composeRule.onNodeWithText("niepokój").assertExists()
    }

    @Test
    fun subTabs_selectAndShowTheMomentsContent() {
        show(NotesPreviewData.empty.copy(selectedTab = NotesTab.MOMENTS))

        composeRule.onNodeWithText("Momenty").assertIsSelected()
        composeRule.onNodeWithText("Lista momentów").assertExists()
        composeRule.onNodeWithText("Archiwum").performClick()
        assertEquals(NotesEvent.TabSelected(NotesTab.ARCHIVE), events.last())
    }
}
