package pl.thelpy.feature.moments.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.MomentPromptSettings
import java.time.LocalTime
import javax.inject.Inject

/**
 * P19: daily prompt limit, "Tylko zapisuj, nie pytaj" and quiet hours. Values are stored as the patient's overrides of
 * the therapist's `MomentDefaults` (D-025) and read by the detection rate limiting (T-063). Local only.
 */
@HiltViewModel
internal class MomentSettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        configRepository: ConfigRepository,
    ) : ViewModel() {
        private val editing = MutableStateFlow<QuietHoursBoundary?>(null)

        val uiState: StateFlow<MomentSettingsUiState> =
            combine(settingsRepository.settings, configRepository.config, editing) { settings, config, editing ->
                val defaults = config?.momentDefaults
                val effective = MomentPromptSettings.resolve(settings, defaults)
                MomentSettingsUiState.Content(
                    dailyPromptLimit = effective.dailyPromptLimit,
                    onlyRecord = effective.onlyRecord,
                    quietHoursStart = effective.quietHoursStart,
                    quietHoursEnd = effective.quietHoursEnd,
                    customized = effective != MomentPromptSettings.resolve(settings.withoutMomentOverrides(), defaults),
                    editing = editing,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MomentSettingsUiState.Loading)

        fun onEvent(event: MomentSettingsEvent) {
            when (event) {
                is MomentSettingsEvent.PromptLimitSelected -> {
                    if (event.limit in
                        AppSettings.PROMPT_LIMIT_RANGE
                    ) {
                        update { it.copy(momentPromptLimit = event.limit) }
                    }
                }

                is MomentSettingsEvent.OnlyRecordChanged -> {
                    update { it.copy(onlyRecordMode = event.enabled) }
                }

                is MomentSettingsEvent.EditQuietHours -> {
                    editing.value = event.boundary
                }

                is MomentSettingsEvent.QuietHoursPicked -> {
                    editing.value?.let { boundary -> pickQuietHours(boundary, event.time) }
                }

                MomentSettingsEvent.TimePickerDismissed -> {
                    editing.value = null
                }

                MomentSettingsEvent.ResetToDefaults -> {
                    update { it.withoutMomentOverrides() }
                }
            }
        }

        private fun pickQuietHours(
            boundary: QuietHoursBoundary,
            time: LocalTime,
        ) {
            editing.value = null
            update {
                when (boundary) {
                    QuietHoursBoundary.START -> it.copy(quietHoursStart = time)
                    QuietHoursBoundary.END -> it.copy(quietHoursEnd = time)
                }
            }
        }

        private fun update(transform: (AppSettings) -> AppSettings) {
            viewModelScope.launch { settingsRepository.update(transform) }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

/** The moment settings back to "use the config" (the only-record switch has no therapist default: off). */
private fun AppSettings.withoutMomentOverrides(): AppSettings =
    copy(momentPromptLimit = null, quietHoursStart = null, quietHoursEnd = null, onlyRecordMode = false)
