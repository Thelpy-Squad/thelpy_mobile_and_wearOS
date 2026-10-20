package pl.thelpy.feature.onboarding.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.model.WatchConnection
import javax.inject.Inject

/** P09 states. */
internal sealed interface LearningUiState {
    data object Loading : LearningUiState

    data class Content(
        /** `PatientConfig.learningPeriodDays` (7 by default). */
        val learningDays: Int,
        /**
         * A watch is connected and sensor data is allowed (P06/P07): the learning week starts with the first data.
         * Otherwise the screen says where to turn both on later.
         */
        val watchReady: Boolean,
        /** "Przejdź do aplikacji" was tapped; the completion flag is being stored. */
        val finishing: Boolean = false,
    ) : LearningUiState
}

internal sealed interface LearningEvent {
    data object Finish : LearningEvent
}

internal sealed interface LearningEffect {
    /** Onboarding completed: `:app` opens Dziś and clears the onboarding back stack. */
    data object Finished : LearningEffect
}

/**
 * P09 Pierwszy tydzień and the end of the onboarding. "Przejdź do aplikacji" persists the learning start date if the
 * watch has already sent data ([LearningPeriodRepository.ensureStarted]; the period starts on the day of the first
 * sensor window, D-036 — P09 never invents a date of its own) and sets `AppSettings.onboardingCompleted`, so the next
 * start opens Dziś.
 */
@HiltViewModel
internal class LearningViewModel
    @Inject
    constructor(
        configRepository: ConfigRepository,
        watchRepository: WatchRepository,
        private val settingsRepository: SettingsRepository,
        private val learningPeriodRepository: LearningPeriodRepository,
    ) : ViewModel() {
        private val finishing = MutableStateFlow(false)
        private val effectChannel = Channel<LearningEffect>(Channel.BUFFERED)
        val effects: Flow<LearningEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<LearningUiState> =
            combine(
                configRepository.config,
                settingsRepository.settings,
                watchRepository.connection,
                finishing,
            ) { config, appSettings, connection, isFinishing ->
                LearningUiState.Content(
                    learningDays = config?.learningPeriodDays ?: LearningPeriodRepository.DEFAULT_LEARNING_PERIOD_DAYS,
                    watchReady = connection is WatchConnection.Connected && appSettings.consents.sensorData,
                    finishing = isFinishing,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = LearningUiState.Loading,
            )

        fun onEvent(event: LearningEvent) {
            when (event) {
                LearningEvent.Finish -> finish()
            }
        }

        /**
         * Failures do not block the patient: without a stored start date the period is still derived from the first
         * window, and without the flag the next start resumes at P06.
         */
        private fun finish() {
            if (finishing.value) return
            finishing.value = true
            viewModelScope.launch {
                runCatching { learningPeriodRepository.ensureStarted() }
                runCatching { settingsRepository.update { it.copy(onboardingCompleted = true) } }
                effectChannel.send(LearningEffect.Finished)
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
