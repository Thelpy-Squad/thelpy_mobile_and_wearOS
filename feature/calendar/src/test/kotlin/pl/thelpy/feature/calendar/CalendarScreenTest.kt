package pl.thelpy.feature.calendar

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import java.time.LocalDate

/** D-097: Kalendarz bound to its ViewModel; selecting days, switching months, rating today (persona P-27). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w412dp-h3000dp")
class CalendarScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    // Monday 2026-03-02 09:00 Warsaw; the next session is Thursday 2026-03-05 at 17:00.
    private val today = LocalDate.of(2026, 3, 2)
    private val ratings = FakeRatingRepository()
    private var rateTodayCalls = 0

    private fun showCalendar() {
        val viewModel =
            CalendarViewModel(FakeConfigRepository(TestData.config), ratings, TestClock(), SavedStateHandle())
        composeRule.setContent {
            ThelpyTheme {
                CalendarRoute(
                    onBack = {},
                    onOpenHelp = {},
                    onOpenProfile = {},
                    onRateToday = { rateTodayCalls++ },
                    viewModel = viewModel,
                )
            }
        }
    }

    @Test
    fun todayIsSelectedAndCanBeRated() {
        showCalendar()

        composeRule.onNode(hasText("Marzec 2026") and isHeading).assertExists()
        composeRule.onNodeWithContentDescription("poniedziałek 2 marca, dziś, bez oceny").assertIsSelected()
        composeRule.onNodeWithText("Poniedziałek, 2 marca").assertExists()
        composeRule.onNodeWithText("Jeszcze bez oceny na dziś").assertExists()

        composeRule.onNodeWithText("Oceń dzień").performClick()

        assertEquals(1, rateTodayCalls)
    }

    @Test
    fun selectingASessionDayShowsTheVisit() {
        showCalendar()

        composeRule.onNodeWithContentDescription("czwartek 5 marca, wizyta o 17:00").performClick()

        composeRule.onNodeWithContentDescription("czwartek 5 marca, wizyta o 17:00").assertIsSelected()
        composeRule.onNodeWithText("Czwartek, 5 marca").assertExists()
        composeRule.onNodeWithText("Wizyta o 17:00, 50 min").assertExists()
        composeRule.onNodeWithText("Oceń dzień").assertDoesNotExist()
    }

    @Test
    fun selectingARatedDayShowsTheFaceAndFeelings() {
        runBlocking { ratings.save(Rating(today.minusDays(1), 4, setOf(Feelings.TIREDNESS, Feelings.CALM))) }
        showCalendar()

        composeRule.onNodeWithContentDescription("niedziela 1 marca, Dość dobry").performClick()

        composeRule.onNodeWithText("Ocena dnia: Dość dobry").assertExists()
        composeRule.onNodeWithText("Spokój").assertExists()
        composeRule.onNodeWithText("Zmęczenie").assertExists()
    }

    @Test
    fun switchingToThePreviousMonthShowsItsVisitAndNoSelection() {
        showCalendar()

        composeRule.onNodeWithContentDescription("Następny miesiąc").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Poprzedni miesiąc").performClick()

        composeRule.onNode(hasText("Luty 2026") and isHeading).assertExists()
        composeRule.onNodeWithText("Wybierz dzień, aby zobaczyć szczegóły.").assertExists()

        composeRule.onNodeWithContentDescription("czwartek 26 lutego, bez oceny, wizyta o 17:00").performClick()

        composeRule.onNodeWithText("Bez oceny tego dnia").assertExists()
        composeRule.onNodeWithText("Wizyta o 17:00, 50 min").assertExists()
    }
}
