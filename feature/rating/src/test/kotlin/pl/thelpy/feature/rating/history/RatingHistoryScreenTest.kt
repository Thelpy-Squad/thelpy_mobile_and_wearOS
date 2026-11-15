package pl.thelpy.feature.rating.history

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDate

/** P14 bound to its ViewModel: switching 7 / 30 dni, most frequent feelings, little data. */
@RunWith(AndroidJUnit4::class)
class RatingHistoryScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 3, 2)
    private val repository = FakeRatingRepository()

    @Test
    fun switchingToThirtyDaysShowsOlderRatings() {
        runBlocking {
            repository.save(Rating(today, 4, setOf(Feelings.CALM)))
            repository.save(Rating(today.minusDays(10), 3, setOf(Feelings.TIREDNESS, Feelings.CALM)))
            repository.save(Rating(today.minusDays(20), 2, setOf(Feelings.TIREDNESS)))
        }
        val viewModel = RatingHistoryViewModel(repository, TestClock())
        composeRule.setContent {
            ThelpyTheme {
                HistoryRoute(onBack = {}, onOpenCalendar = {}, onHelp = {}, onProfile = {}, viewModel = viewModel)
            }
        }

        composeRule.onNodeWithText("7 dni").assertIsSelected()
        composeRule.onNodeWithText("Ostatnie 7 dni").assertExists()
        composeRule.onNodeWithText("Nic tu jeszcze nie ma").assertExists()

        composeRule.onNodeWithText("30 dni").performClick()

        composeRule.onNodeWithText("30 dni").assertIsSelected()
        composeRule.onNodeWithText("7 dni").assertIsNotSelected()
        composeRule.onNodeWithText("Ostatnie 30 dni").assertExists()
        composeRule.onNodeWithText("Najczęstsze uczucia").performScrollTo()
        composeRule.onNodeWithText("Spokój").assertExists()
        composeRule.onNodeWithText("Zmęczenie").assertExists()
        composeRule.onNodeWithText("Nic tu jeszcze nie ma").assertDoesNotExist()
    }

    /** D-097: P14 leads to the calendar. */
    @Test
    fun seeCalendarOpensTheCalendar() {
        var opened = 0
        val viewModel = RatingHistoryViewModel(repository, TestClock())
        composeRule.setContent {
            ThelpyTheme {
                HistoryRoute(
                    onBack = {},
                    onOpenCalendar = { opened++ },
                    onHelp = {},
                    onProfile = {},
                    viewModel = viewModel,
                )
            }
        }

        composeRule.onNodeWithText("Zobacz kalendarz").performScrollTo().performClick()

        assertEquals(1, opened)
    }
}
