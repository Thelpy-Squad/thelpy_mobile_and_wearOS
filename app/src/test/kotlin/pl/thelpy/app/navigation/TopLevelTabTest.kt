package pl.thelpy.app.navigation

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.model.WidgetType

/** T-030: bottom tabs from the enabled widgets (SPEC §5.1). */
internal class TopLevelTabTest {
    @Test
    fun allWidgetsGiveThreeTabsInOrder() {
        val tabs = topLevelTabsFor(WidgetType.entries.toSet())

        assertEquals(listOf(TopLevelTab.TODAY, TopLevelTab.NOTES, TopLevelTab.THERAPY), tabs)
    }

    @Test
    fun withoutHomeworkTherapyIsHidden() {
        val tabs = topLevelTabsFor(setOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.NOTES))

        assertEquals(listOf(TopLevelTab.TODAY, TopLevelTab.NOTES), tabs)
    }

    @Test
    fun notesTabNeedsNotesOrMoments() {
        assertEquals(listOf(TopLevelTab.TODAY, TopLevelTab.NOTES), topLevelTabsFor(setOf(WidgetType.NOTES)))
        assertEquals(listOf(TopLevelTab.TODAY, TopLevelTab.NOTES), topLevelTabsFor(setOf(WidgetType.MOMENTS)))
    }

    @Test
    fun unknownAndReservedWidgetsAddNoTab() {
        val tabs =
            topLevelTabsFor(
                setOf(
                    WidgetType.UNKNOWN,
                    WidgetType.INSIGHT,
                    WidgetType.EXERCISES,
                    WidgetType.QUESTIONNAIRES,
                    WidgetType.HOMEWORK,
                ),
            )

        assertEquals(listOf(TopLevelTab.TODAY, TopLevelTab.THERAPY), tabs)
    }

    @Test
    fun singleWidgetLeavesOnlyTodayWhichHidesTheBar() {
        val tabs = topLevelTabsFor(setOf(WidgetType.WELLBEING_RATING))

        assertEquals(listOf(TopLevelTab.TODAY), tabs)
        assert(tabs.size < MIN_TABS_FOR_BOTTOM_BAR)
    }
}
