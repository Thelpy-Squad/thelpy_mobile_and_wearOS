package pl.thelpy.feature.rating

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.repository.NoteCycleSync
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.Rating
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeNotesRepository
import pl.thelpy.core.testing.fakes.repository.FakeRatingRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.core.testing.jvm.TestClock
import pl.thelpy.feature.rating.navigation.RatingFaceRoute
import pl.thelpy.feature.rating.navigation.RatingFeelingsRoute
import pl.thelpy.feature.rating.navigation.RatingSavedRoute
import java.time.LocalDate

/** PLAN T-033: select 3 feelings → face 4 → saved; a restarted ViewModel shows today's rating. */
@RunWith(AndroidJUnit4::class)
class RatingFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val clock = TestClock()
    private val repository = FakeRatingRepository()
    private val config = FakeConfigRepository(TestData.config)
    private val notes = FakeNotesRepository(clock)
    private val takeToSession = TakeToSession(notes, NoteCycleSync(config, notes, SessionCalendar(clock)))

    @Test
    fun threeFeelingsFaceFourSavedAndRestoredAfterRestart() {
        var viewModel by mutableStateOf(RatingViewModel(repository, config, takeToSession, clock))
        var finished = false
        lateinit var navController: NavHostController
        composeRule.setContent {
            ThelpyTheme {
                navController = rememberNavController()
                NavHost(navController = navController, startDestination = RatingFeelingsRoute) {
                    composable<RatingFeelingsRoute> {
                        FeelingsRoute(
                            viewModel = viewModel,
                            onNext = { navController.navigate(RatingFaceRoute) },
                            onBack = {},
                            onHelp = {},
                            onProfile = {},
                        )
                    }
                    composable<RatingFaceRoute> {
                        FaceRoute(
                            viewModel = viewModel,
                            onSaveSuccess = { navController.navigate(RatingSavedRoute) },
                            onBack = { navController.popBackStack() },
                            onHelp = {},
                            onProfile = {},
                        )
                    }
                    composable<RatingSavedRoute> {
                        SavedRoute(
                            viewModel = viewModel,
                            onBackToToday = { finished = true },
                            onOpenHistory = {},
                            onHelp = {},
                            onProfile = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Co było dziś obecne?").assertExists()
        composeRule.onNodeWithText("Dalej").assertIsNotEnabled()
        // 20 feelings in two sections (D-095): the difficult ones may sit below the fold.
        listOf(
            "Spokój",
            "Zmęczenie",
            "Niepokój",
        ).forEach { composeRule.onNodeWithText(it).performScrollTo().performClick() }
        composeRule.onNodeWithText("Wybrano: 3").assertExists()
        composeRule.onNodeWithText("Dalej").assertIsEnabled().performClick()

        composeRule.onNodeWithText("Jak oceniasz cały dzień?").assertExists()
        composeRule.onNodeWithText("Zapisz").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Dość dobry").performClick()
        composeRule.onNodeWithText("Zapisz").assertIsEnabled().performClick()

        composeRule.waitUntil { composeRule.onAllNodesWithTextExists("Zapisano ocenę na dziś") }
        composeRule.onNodeWithText("Wróć do Dziś").performClick()
        assertTrue(finished)
        val today = LocalDate.of(2026, 3, 2)
        assertEquals(
            Rating(today, face = 4, feelings = setOf(Feelings.CALM, Feelings.TIREDNESS, Feelings.UNEASE)),
            repository.ratingsFlow.value[today],
        )

        // Restart: a fresh ViewModel over the same storage, flow opened again.
        composeRule.runOnIdle {
            viewModel = RatingViewModel(repository, config, takeToSession, clock)
            navController.popBackStack(RatingFeelingsRoute, inclusive = false)
        }
        listOf("Spokój", "Zmęczenie", "Niepokój").forEach { composeRule.onNodeWithText(it).assertIsOn() }
        composeRule.onNodeWithText("Radość").assertIsOff()
        composeRule.onNodeWithText("Dalej").performClick()
        composeRule.onNodeWithContentDescription("Dość dobry").assertIsSelected()
    }

    private fun ComposeContentTestRule.onAllNodesWithTextExists(text: String): Boolean =
        onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
}
