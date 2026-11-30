package pl.thelpy.feature.onboarding.applock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.data.repository.SettingsRepository
import javax.inject.Inject

/** P08 states (SPEC §5.2 "choose, set"). */
internal sealed interface AppLockUiState {
    data object Loading : AppLockUiState

    data class Content(
        /** `AppSettings.appLockEnabled`, default on. */
        val enabled: Boolean,
        /**
         * `false` when the phone has no screen lock: the lock cannot be enforced (T-071 needs biometrics or the device
         * credential), so the screen asks the patient to set one. `true` until the route has checked.
         */
        val deviceLockSet: Boolean = true,
        /** "Przejdź do aplikacji" was tapped; the completion flag is being stored. */
        val finishing: Boolean = false,
    ) : AppLockUiState
}

internal sealed interface AppLockEvent {
    data class EnabledChanged(
        val enabled: Boolean,
    ) : AppLockEvent

    /** Reported by the route on every resume (the patient may come back from the security settings). */
    data class DeviceLockChecked(
        val set: Boolean,
    ) : AppLockEvent

    /** "Przejdź do aplikacji": the last onboarding step. */
    data object Finish : AppLockEvent
}

internal sealed interface AppLockEffect {
    /** Onboarding completed: `:app` opens Dziś and clears the onboarding back stack. */
    data object Finished : AppLockEffect
}

/**
 * P08 Blokada aplikacji, the last onboarding step since P09 was dropped (D-102): stores the choice, and "Przejdź do
 * aplikacji" persists the learning start date if the watch has already sent data
 * ([LearningPeriodRepository.ensureStarted], D-036) and sets `AppSettings.onboardingCompleted`.
 */
@HiltViewModel
internal class AppLockViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val learningPeriodRepository: LearningPeriodRepository,
    ) : ViewModel() {
        private val deviceLockSet = MutableStateFlow(true)
        private val finishing = MutableStateFlow(false)
        private val effectChannel = Channel<AppLockEffect>(Channel.BUFFERED)
        val effects: Flow<AppLockEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<AppLockUiState> =
            combine(
                settingsRepository.settings.map { it.appLockEnabled }.distinctUntilChanged(),
                deviceLockSet,
                finishing,
            ) { enabled, lockSet, isFinishing ->
                AppLockUiState.Content(enabled = enabled, deviceLockSet = lockSet, finishing = isFinishing)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = AppLockUiState.Loading,
            )

        fun onEvent(event: AppLockEvent) {
            when (event) {
                is AppLockEvent.EnabledChanged -> {
                    viewModelScope.launch { settingsRepository.update { it.copy(appLockEnabled = event.enabled) } }
                }

                is AppLockEvent.DeviceLockChecked -> {
                    deviceLockSet.value = event.set
                }

                AppLockEvent.Finish -> {
                    finish()
                }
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
                effectChannel.send(AppLockEffect.Finished)
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
