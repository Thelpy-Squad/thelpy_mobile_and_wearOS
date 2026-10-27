package pl.thelpy.core.designsystem.component

import androidx.compose.runtime.Immutable

/** Arrangement of an [EmotionGroup]. */
public enum class EmotionGroupLayout {
    /** One line per row of the feelings list; all rows scroll horizontally together. */
    Rows,

    /** All feelings wrapped onto as many lines as needed (no horizontal scroll). */
    Wrap,
}

/**
 * Group of a feeling (D-095): tints its chip (light green / light sand, never red) and names its section in an
 * [EmotionGroup].
 */
public enum class EmotionTone {
    Pleasant,
    Difficult,
}

/**
 * One section of an [EmotionGroup] (D-095): its [rows] of labels and the [tone] that tints its chips and names it
 * ("Przyjemne" / "Trudne"). `null` tone = an untitled section with the neutral chip look.
 */
@Immutable
public data class EmotionSection(
    val tone: EmotionTone?,
    val rows: List<List<String>>,
)
