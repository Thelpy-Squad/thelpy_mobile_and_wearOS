package pl.thelpy.feature.calendar

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T-081 checks for Kalendarz (D-097): every state at font scale 1 and 2. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h3000dp")
class CalendarAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val states =
        mapOf(
            "content" to CalendarPreviewData.content(),
            "rate today" to CalendarPreviewData.content(todayRated = false),
            "no selection" to CalendarPreviewData.content(selected = null),
            "empty" to CalendarUiState.Empty(canRate = true),
            "empty, cannot rate" to CalendarUiState.Empty(canRate = false),
        )

    @Test
    fun everyStateIsAccessible() = checkAllStates(fontScale = 1f)

    @Test
    fun everyStateIsAccessibleAtFontScale2() = checkAllStates(fontScale = LARGE_FONT_SCALE)

    @Test
    fun monthChangesAreAnnounced() {
        ScreenSwitcher(composeRule, fontScale = 1f).show {
            CalendarScreen(state = CalendarPreviewData.content(), onEvent = {})
        }

        composeRule.onNode(hasText("Marzec 2026") and isHeading and hasLiveRegion).assertExists()
    }

    private fun checkAllStates(fontScale: Float) {
        val switcher = ScreenSwitcher(composeRule, fontScale)
        states.forEach { (name, state) ->
            switcher.show { CalendarScreen(state = state, onEvent = {}) }
            composeRule.assertScreenAccessible("$name @ $fontScale")
        }
    }
}
