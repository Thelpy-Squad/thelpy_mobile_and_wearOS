package pl.thelpy.feature.moments.settings

import java.time.LocalTime

/** P19 Ustawienia momentów. */
internal sealed interface MomentSettingsUiState {
    data object Loading : MomentSettingsUiState

    /**
     * The settings in effect (the patient's choices over the therapist's defaults, D-025).
     *
     * @param customized at least one value differs from the therapist's defaults ("Przywróć ustawienia terapeuty").
     * @param editing which quiet-hours boundary the time picker is open for, `null` when closed.
     */
    data class Content(
        val dailyPromptLimit: Int,
        val onlyRecord: Boolean,
        val quietHoursStart: LocalTime,
        val quietHoursEnd: LocalTime,
        val customized: Boolean,
        val editing: QuietHoursBoundary? = null,
    ) : MomentSettingsUiState
}

internal enum class QuietHoursBoundary { START, END }

internal sealed interface MomentSettingsEvent {
    data class PromptLimitSelected(
        val limit: Int,
    ) : MomentSettingsEvent

    data class OnlyRecordChanged(
        val enabled: Boolean,
    ) : MomentSettingsEvent

    data class EditQuietHours(
        val boundary: QuietHoursBoundary,
    ) : MomentSettingsEvent

    data class QuietHoursPicked(
        val time: LocalTime,
    ) : MomentSettingsEvent

    data object TimePickerDismissed : MomentSettingsEvent

    /** Back to the therapist's defaults (clears the overrides). */
    data object ResetToDefaults : MomentSettingsEvent
}
