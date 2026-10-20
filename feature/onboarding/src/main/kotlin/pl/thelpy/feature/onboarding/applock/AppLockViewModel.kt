package pl.thelpy.feature.onboarding.applock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
}

/** P08 Blokada aplikacji: stores the choice; enforcement (BiometricPrompt, 5 min timeout) comes with T-071. */
@HiltViewModel
internal class AppLockViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val deviceLockSet = MutableStateFlow(true)

        val uiState: StateFlow<AppLockUiState> =
            combine(
                settingsRepository.settings.map { it.appLockEnabled }.distinctUntilChanged(),
                deviceLockSet,
            ) { enabled, lockSet ->
                AppLockUiState.Content(enabled = enabled, deviceLockSet = lockSet)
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
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
