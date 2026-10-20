package pl.thelpy.core.designsystem.catalog

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import pl.thelpy.core.designsystem.component.CodeInputShowcase
import pl.thelpy.core.designsystem.component.EmotionChipShowcase
import pl.thelpy.core.designsystem.component.EmotionGroupShowcase
import pl.thelpy.core.designsystem.component.EmptyStateSamples
import pl.thelpy.core.designsystem.component.FaceScaleShowcase
import pl.thelpy.core.designsystem.component.HelpButtonShowcase
import pl.thelpy.core.designsystem.component.HelplineRowSamples
import pl.thelpy.core.designsystem.component.MomentCardSamples
import pl.thelpy.core.designsystem.component.MoodHistorySamples
import pl.thelpy.core.designsystem.component.NoteSectionShowcase
import pl.thelpy.core.designsystem.component.SamplesShowcase
import pl.thelpy.core.designsystem.component.SessionCardSamples
import pl.thelpy.core.designsystem.component.ShowcaseSample
import pl.thelpy.core.designsystem.component.StepDotsShowcase
import pl.thelpy.core.designsystem.component.TakeToSessionButtonShowcase
import pl.thelpy.core.designsystem.component.TaskItemSamples
import pl.thelpy.core.designsystem.component.TensionChartSamples
import pl.thelpy.core.designsystem.component.ThelpyBannerSamples
import pl.thelpy.core.designsystem.component.ThelpyBottomBarShowcase
import pl.thelpy.core.designsystem.component.ThelpyBottomSheetSamples
import pl.thelpy.core.designsystem.component.ThelpyButtonShowcase
import pl.thelpy.core.designsystem.component.ThelpySnackbarSamples
import pl.thelpy.core.designsystem.component.ThelpyTopBarShowcase
import pl.thelpy.core.designsystem.component.ToggleRowShowcase
import pl.thelpy.core.designsystem.component.WidgetCardSamples
import pl.thelpy.core.designsystem.theme.TokensSheet

/** Groups of the design system catalog (T-017), in the order they are listed. */
public enum class CatalogSection {
    /** Colors, type scale, spacing and shapes (SPEC §3). */
    Tokens,

    /** Buttons, bars and step dots (T-013). */
    Actions,

    /** Feelings, face scale, code, toggles and notes (T-014). */
    Input,

    /** Cards, rows, banners, snackbar and sheet (T-015). */
    Content,

    /** Tension chart and mood history (T-016). */
    DataViz,
}

/**
 * One page of the debug-only design system catalog (T-017). [name] is the composable's name, [specId] its SPEC §4 id
 * (`C01`…, `null` for the tokens sheet), [content] draws every variant and state — the same showcase the Roborazzi
 * baselines of `:core:designsystem` use. [scrollsItself] is `true` when [content] already scrolls vertically, so the
 * host must give it a bounded height instead of wrapping it in a vertical scroll.
 */
public class CatalogEntry internal constructor(
    public val id: String,
    public val name: String,
    public val specId: String?,
    public val section: CatalogSection,
    public val scrollsItself: Boolean = false,
    public val content: @Composable (Modifier) -> Unit,
)

/**
 * Registry of every component of `:core:designsystem` for the debug catalog in `:app` (T-017). The showcases stay
 * `internal`; this is their only public door. Developer UI: labels inside the showcases are not translated. Unused in
 * release builds, where R8 removes it.
 */
public object ThelpyCatalog {
    public val entries: List<CatalogEntry> =
        listOf(
            CatalogEntry("tokens", "Tokens", null, CatalogSection.Tokens, scrollsItself = true) { TokensSheet(it) },
            CatalogEntry("thelpy_button", "ThelpyButton", "C01", CatalogSection.Actions) { ThelpyButtonShowcase(it) },
            CatalogEntry("thelpy_top_bar", "ThelpyTopBar", "C02", CatalogSection.Actions) { ThelpyTopBarShowcase(it) },
            CatalogEntry("thelpy_bottom_bar", "ThelpyBottomBar", "C03", CatalogSection.Actions) {
                ThelpyBottomBarShowcase(it)
            },
            CatalogEntry("help_button", "HelpButton", "C04", CatalogSection.Actions) { HelpButtonShowcase(it) },
            CatalogEntry("take_to_session_button", "TakeToSessionButton", "C14", CatalogSection.Actions) {
                TakeToSessionButtonShowcase(it)
            },
            CatalogEntry("step_dots", "StepDots", "C24", CatalogSection.Actions) { StepDotsShowcase(it) },
            CatalogEntry("emotion_chip", "EmotionChip", "C06", CatalogSection.Input) { EmotionChipShowcase(it) },
            CatalogEntry("emotion_group", "EmotionGroup", "C07", CatalogSection.Input) { EmotionGroupShowcase(it) },
            CatalogEntry("face_scale", "FaceScale", "C08", CatalogSection.Input) { FaceScaleShowcase(it) },
            CatalogEntry("note_section", "NoteSection", "C13", CatalogSection.Input) { NoteSectionShowcase(it) },
            CatalogEntry("toggle_row", "ToggleRow", "C19", CatalogSection.Input) { ToggleRowShowcase(it) },
            CatalogEntry("code_input", "CodeInput", "C20", CatalogSection.Input) { CodeInputShowcase(it) },
            samplesEntry("widget_card", "WidgetCard", "C05", CatalogSection.Content, WidgetCardSamples),
            samplesEntry("moment_card", "MomentCard", "C10", CatalogSection.Content, MomentCardSamples),
            samplesEntry("task_item", "TaskItem", "C12", CatalogSection.Content, TaskItemSamples),
            samplesEntry("session_card", "SessionCard", "C15", CatalogSection.Content, SessionCardSamples),
            samplesEntry(
                "thelpy_bottom_sheet",
                "ThelpyBottomSheet",
                "C17",
                CatalogSection.Content,
                ThelpyBottomSheetSamples,
            ),
            samplesEntry("helpline_row", "HelplineRow", "C18", CatalogSection.Content, HelplineRowSamples),
            samplesEntry("empty_state", "EmptyState", "C21", CatalogSection.Content, EmptyStateSamples),
            samplesEntry("thelpy_banner", "ThelpyBanner", "C22", CatalogSection.Content, ThelpyBannerSamples),
            samplesEntry(
                "thelpy_snackbar_host",
                "ThelpySnackbarHost",
                "C23",
                CatalogSection.Content,
                ThelpySnackbarSamples,
            ),
            samplesEntry("mood_history", "MoodHistory", "C09", CatalogSection.DataViz, MoodHistorySamples),
            samplesEntry("tension_chart", "TensionChart", "C11", CatalogSection.DataViz, TensionChartSamples),
        )

    /** The entry with [id], or `null`. */
    public fun entry(id: String): CatalogEntry? = entries.firstOrNull { it.id == id }
}

private fun samplesEntry(
    id: String,
    name: String,
    specId: String,
    section: CatalogSection,
    samples: List<ShowcaseSample>,
): CatalogEntry = CatalogEntry(id, name, specId, section) { SamplesShowcase(samples, it) }
