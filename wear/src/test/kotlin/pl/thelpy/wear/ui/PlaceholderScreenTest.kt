package pl.thelpy.wear.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.wear.ui.theme.ThelpyWearTheme

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w227dp-h227dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class PlaceholderScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsTheAppName() {
        composeRule.setContent {
            ThelpyWearTheme {
                PlaceholderScreen()
            }
        }

        composeRule.onNodeWithText("Thelpy").assertIsDisplayed()
        composeRule.onNodeWithText("Aplikacja na zegarek").assertIsDisplayed()
    }
}
