package pl.thelpy.app.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import pl.thelpy.app.R
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.model.WidgetType
import pl.thelpy.feature.notes.navigation.NotesRoute
import pl.thelpy.feature.tasks.navigation.TherapyRoute
import pl.thelpy.feature.today.navigation.TodayRoute

/** A bottom tab: its root [route] (a `@Serializable` route object of the owning feature), label and icon. */
internal enum class TopLevelTab(
    val route: Any,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    TODAY(TodayRoute, R.string.tab_today, ThelpyIcons.Today),
    NOTES(NotesRoute, R.string.tab_notes, ThelpyIcons.Notes),
    THERAPY(TherapyRoute, R.string.tab_therapy, ThelpyIcons.Therapy),
}

/**
 * Bottom tabs for the enabled widgets (SPEC §5.1): Dziś always; Notes when NOTES or MOMENTS is enabled; Terapia when
 * HOMEWORK is enabled. Any other type (INSIGHT, EXERCISES, QUESTIONNAIRES — reserved — and UNKNOWN) adds no tab.
 */
internal fun topLevelTabsFor(widgets: Set<WidgetType>): List<TopLevelTab> =
    buildList {
        add(TopLevelTab.TODAY)
        if (WidgetType.NOTES in widgets || WidgetType.MOMENTS in widgets) add(TopLevelTab.NOTES)
        if (WidgetType.HOMEWORK in widgets) add(TopLevelTab.THERAPY)
    }

/** With only Dziś there is nothing to switch to, so the bottom bar is hidden (single-widget scenario). */
internal const val MIN_TABS_FOR_BOTTOM_BAR: Int = 2
