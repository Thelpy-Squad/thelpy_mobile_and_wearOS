package pl.thelpy.feature.today

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T-081 for P10/P20/P32: every state at font scale 1 and 2 (headings, labels, touch targets, no clipped text). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h3000dp")
class TodayAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val states =
        mapOf(
            "no rating" to TodayPreviewData.noRating,
            "rated" to TodayPreviewData.rated,
            "learning" to TodayPreviewData.learning,
            "single widget" to TodayPreviewData.singleWidget,
            "session day" to TodayPreviewData.sessionDay,
            "therapy ended" to TodayPreviewData.therapyEnded,
            "error" to TodayUiState.Error,
        )

    @Test
    fun everyStateIsAccessible() = checkAllStates(fontScale = 1f)

    @Test
    fun everyStateIsAccessibleAtFontScale2() = checkAllStates(fontScale = LARGE_FONT_SCALE)

    @Test
    fun greetingIsAHeadingAndMarkMomentIsAButton() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { TodayScreen(TodayPreviewData.noRating, onEvent = {}) }

        composeRule.onNode(hasText("Dzień dobry") and isHeading).assertExists()
        composeRule.onNodeWithText("Oznacz moment").assertHasClickAction()
    }

    /** D-097: the calendar card describes the week in words and its action opens the calendar. */
    @Test
    fun calendarCardDescribesTheWeekAndOpensTheCalendar() {
        val events = mutableListOf<TodayEvent>()
        ScreenSwitcher(composeRule, fontScale = 1f).show {
            TodayScreen(TodayPreviewData.rated, onEvent = { events += it })
        }

        composeRule
            .onNodeWithContentDescription("czwartek 5 marca: bez oceny, wizyta", substring = true)
            .assertExists()
        composeRule.onNodeWithText("Zobacz kalendarz").performScrollTo().performClick()

        assertEquals(listOf<TodayEvent>(TodayEvent.OpenCalendar), events)
    }

    @Test
    fun errorIsAnnouncedAsALiveRegion() {
        ScreenSwitcher(composeRule, fontScale = 1f).show { TodayScreen(TodayUiState.Error, onEvent = {}) }

        composeRule.onNode(hasLiveRegion and hasText("Nie udało się połączyć", substring = true)).assertExists()
        composeRule.onNodeWithText("Spróbuj ponownie").assertHasClickAction()
    }

    private fun checkAllStates(fontScale: Float) {
        val switcher = ScreenSwitcher(composeRule, fontScale)
        states.forEach { (name, state) ->
            switcher.show { TodayScreen(state = state, onEvent = {}) }
            composeRule.assertScreenAccessible("$name @ $fontScale")
        }
    }
}
