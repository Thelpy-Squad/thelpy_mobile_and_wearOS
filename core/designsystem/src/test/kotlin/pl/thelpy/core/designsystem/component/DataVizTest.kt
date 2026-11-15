package pl.thelpy.core.designsystem.component

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.DarkThelpyColors
import pl.thelpy.core.designsystem.theme.LightThelpyColors
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** T-016: data summaries in words (accessibility) and the tension color scale. */
@RunWith(AndroidJUnit4::class)
class DataVizTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun assertSingleDescription(expected: String) {
        composeRule
            .onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(expected)))
            .assertExists()
    }

    @Test
    fun tensionChart_describesBeforeAtAndAfterTheMoment() {
        composeRule.setContent {
            ThelpyTheme { TensionChart(series = SampleTensionSeries, markerIndex = 15, timeLabel = "14:32") }
        }
        assertSingleDescription(
            "Napięcie ciała w ciągu 30 minut wokół momentu z 14:32. Przed: średnie, w momencie: większe, po: średnie.",
        )
    }

    @Test
    fun tensionChart_withoutTimeOrMarker_usesTheMiddleSample() {
        composeRule.setContent { ThelpyTheme { TensionChart(series = listOf(0.1f, 0.5f, 0.9f)) } }
        assertSingleDescription(
            "Napięcie ciała w ciągu 30 minut wokół momentu. Przed: małe, w momencie: średnie, po: większe.",
        )
    }

    @Test
    fun tensionChart_empty_saysThereIsNoData() {
        composeRule.setContent { ThelpyTheme { TensionChart(series = emptyList(), timeLabel = "14:32") } }
        assertSingleDescription("Brak danych o napięciu.")
    }

    @Test
    fun tensionChart_axisLabelsAreNotReadSeparately() {
        composeRule.setContent { ThelpyTheme { TensionChart(series = SampleTensionSeries, timeLabel = "14:32") } }
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).assertDoesNotExist()
    }

    @Test
    fun tensionSummary_levelsAndEdges() {
        assertNull(tensionSummary(emptyList(), markerIndex = 3))
        assertEquals(
            TensionSummary(before = null, at = TensionLevel.High, after = TensionLevel.Low),
            tensionSummary(listOf(0.9f, 0.1f, 0.2f), markerIndex = 0),
        )
        assertEquals(
            TensionSummary(before = TensionLevel.Mid, at = TensionLevel.Low, after = null),
            tensionSummary(listOf(0.5f, 0.4f, 0f), markerIndex = 2),
        )
        // Out-of-range values are clamped, an invalid marker falls back to the middle sample.
        assertEquals(
            TensionSummary(before = TensionLevel.Low, at = TensionLevel.High, after = TensionLevel.High),
            tensionSummary(listOf(-1f, 2f, 1f), markerIndex = 7),
        )
    }

    @Test
    fun tensionLevel_thirdsOfTheScale() {
        assertEquals(TensionLevel.Low, tensionLevel(0f))
        assertEquals(TensionLevel.Low, tensionLevel(0.33f))
        assertEquals(TensionLevel.Mid, tensionLevel(0.34f))
        assertEquals(TensionLevel.Mid, tensionLevel(0.66f))
        assertEquals(TensionLevel.High, tensionLevel(0.67f))
        assertEquals(TensionLevel.High, tensionLevel(1f))
    }

    @Test
    fun tensionColor_usesOnlyTheTensionScale() {
        listOf(LightThelpyColors, DarkThelpyColors).forEach { colors ->
            assertEquals(colors.tensionCalm.toArgb(), tensionColor(0f, colors).toArgb())
            assertEquals(colors.tensionCalm.toArgb(), tensionColor(-1f, colors).toArgb())
            assertEquals(colors.tensionNeutral.toArgb(), tensionColor(0.5f, colors).toArgb())
            assertEquals(colors.tensionHigh.toArgb(), tensionColor(1f, colors).toArgb())
            assertEquals(colors.tensionHigh.toArgb(), tensionColor(3f, colors).toArgb())
        }
    }

    @Test
    fun moodHistory_week_describesEveryDay() {
        val days = listOf(DayMood("pn", 5, "poniedziałek"), DayMood("wt", null, "wtorek"), DayMood("śr", 1))
        composeRule.setContent { ThelpyTheme { MoodHistory(days = days) } }
        assertSingleDescription("Ocenione dni: 2 z 3. poniedziałek: Dobry, wtorek: bez oceny, śr: Bardzo trudny.")
    }

    @Test
    fun moodHistory_month_countsRatings() {
        val days = listOf(4, null, 2, 4, 4, null, 2).mapIndexed { i, face -> DayMood("${i + 1}", face) }
        composeRule.setContent { ThelpyTheme { MoodHistory(days = days, mode = MoodHistoryMode.Month) } }
        assertSingleDescription("Ocenione dni: 5 z 7. Trudny: 2, Dość dobry: 3.")
    }

    @Test
    fun moodHistory_withoutRatings_saysSo() {
        composeRule.setContent { ThelpyTheme { MoodHistory(days = listOf(DayMood("pn", null))) } }
        assertSingleDescription("Brak ocen w tym okresie.")
    }

    @Test
    fun moodHistory_week_namesTheVisitDay() {
        val days = listOf(DayMood("pn", 4, "poniedziałek"), DayMood("wt", null, "wtorek", session = true))
        composeRule.setContent { ThelpyTheme { MoodHistory(days = days) } }
        assertSingleDescription("Ocenione dni: 1 z 2. poniedziałek: Dość dobry, wtorek: bez oceny, wizyta.")
    }

    @Test
    fun moodHistory_visitWithoutRatings_isStillDescribed() {
        val days = listOf(DayMood("pn", null, "poniedziałek", session = true))
        composeRule.setContent { ThelpyTheme { MoodHistory(days = days) } }
        assertSingleDescription("Ocenione dni: 0 z 1. poniedziałek: bez oceny, wizyta.")
    }

    @Test
    fun moodCalendarDay_isOneSelectableStopWithItsDescription() {
        var clicks = 0
        composeRule.setContent {
            ThelpyTheme {
                MoodCalendarDay(
                    day = "5",
                    face = 4,
                    session = true,
                    today = false,
                    selected = true,
                    contentDescription = "czwartek 5 marca, Dość dobry, wizyta o 17:00",
                    onClick = { clicks++ },
                )
            }
        }
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("czwartek 5 marca, Dość dobry, wizyta o 17:00"),
                ),
            ).assertIsSelected()
            .performClick()
        assertEquals(1, clicks)
        // The day number is part of the description, not a separate stop.
        composeRule.onNodeWithText("5").assertDoesNotExist()
    }

    @Test(expected = IllegalArgumentException::class)
    fun dayMood_rejectsFaceOutsideScale() {
        DayMood("pn", 6)
    }
}
