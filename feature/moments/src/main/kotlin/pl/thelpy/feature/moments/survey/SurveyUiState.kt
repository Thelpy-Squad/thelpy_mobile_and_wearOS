package pl.thelpy.feature.moments.survey

/** Arousal field test: the random survey "Jak się teraz czujesz?", opened from its notification. */
internal sealed interface SurveyUiState {
    data object Loading : SurveyUiState

    /** The survey is unknown (a stale notification or deep link), or the test is off. */
    data object NotFound : SurveyUiState

    /**
     * @param arousal "Pobudzenie" 0–100, `null` until the patient chooses a position.
     * @param valence "Nastrój" 0–100, `null` until the patient chooses a position.
     * @param alreadyAnswered the survey was answered before: the stored sliders are shown and can be changed.
     */
    data class Content(
        val arousal: Int?,
        val valence: Int?,
        val alreadyAnswered: Boolean,
        val saving: Boolean = false,
    ) : SurveyUiState {
        /** Both sliders are set; nothing else is asked. */
        val canSave: Boolean get() = arousal != null && valence != null
    }
}

internal sealed interface SurveyEvent {
    data class ArousalChanged(
        val value: Int,
    ) : SurveyEvent

    data class ValenceChanged(
        val value: Int,
    ) : SurveyEvent

    data object Save : SurveyEvent

    /** "Nie teraz" (or "Wróć" after NotFound): leave without storing anything. */
    data object Close : SurveyEvent
}

internal sealed interface SurveyEffect {
    /** Saved or dismissed: close the screen. */
    data object Close : SurveyEffect
}
