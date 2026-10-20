package pl.thelpy.feature.onboarding.consents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import javax.inject.Inject

/** P07 states. */
internal sealed interface ConsentsUiState {
    data object Loading : ConsentsUiState

    data class Content(
        val consents: Consents,
        /**
         * The patient wanted notifications but the system does not allow them (permission denied on API 33+, or
         * notifications turned off for the app): the toggle stays off and the screen points to the system settings.
         */
        val notificationsBlocked: Boolean = false,
    ) : ConsentsUiState
}

/**
 * P07 events. The route resolves `POST_NOTIFICATIONS` (a platform concern) and reports the outcome; the ViewModel only
 * stores consents.
 */
internal sealed interface ConsentsEvent {
    /** The patient turned notifications on and the permission request (or check) finished. */
    data class NotificationPermissionResult(
        val granted: Boolean,
    ) : ConsentsEvent

    /** The screen came back to the foreground (e.g. from the system settings); [granted] is the current state. */
    data class NotificationPermissionChecked(
        val granted: Boolean,
    ) : ConsentsEvent

    data object NotificationsOff : ConsentsEvent

    data class SensorDataChanged(
        val enabled: Boolean,
    ) : ConsentsEvent

    data class MomentCountersChanged(
        val enabled: Boolean,
    ) : ConsentsEvent
}

/**
 * P07 Zgody: notifications, sensor data (processed on the phone), moment counters on the server. Every change is stored
 * at once in `AppSettings.consents` (all off until the patient turns them on, `Consents`); reminders (T-042) and the
 * moment-counter upload react to the stored values.
 */
@HiltViewModel
internal class ConsentsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val notificationsBlocked = MutableStateFlow(false)

        val uiState: StateFlow<ConsentsUiState> =
            combine(settingsRepository.settings.map { it.consents }, notificationsBlocked) { consents, blocked ->
                ConsentsUiState.Content(consents = consents, notificationsBlocked = blocked)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = ConsentsUiState.Loading,
            )

        fun onEvent(event: ConsentsEvent) {
            when (event) {
                is ConsentsEvent.NotificationPermissionResult -> {
                    notificationsBlocked.value = !event.granted
                    updateConsents { it.copy(notifications = event.granted) }
                }

                is ConsentsEvent.NotificationPermissionChecked -> {
                    onPermissionChecked(event.granted)
                }

                ConsentsEvent.NotificationsOff -> {
                    notificationsBlocked.value = false
                    updateConsents { it.copy(notifications = false) }
                }

                is ConsentsEvent.SensorDataChanged -> {
                    updateConsents { it.copy(sensorData = event.enabled) }
                }

                is ConsentsEvent.MomentCountersChanged -> {
                    updateConsents { it.copy(momentCounters = event.enabled) }
                }
            }
        }

        /**
         * Allowed again after the patient was sent to the settings → notifications on. Revoked while the consent is
         * on → the consent follows the system (reminders would not show anyway) and the screen explains why.
         */
        private fun onPermissionChecked(granted: Boolean) {
            viewModelScope.launch {
                val consented =
                    settingsRepository.settings
                        .first()
                        .consents.notifications
                when {
                    granted && notificationsBlocked.value -> {
                        notificationsBlocked.value = false
                        settingsRepository.update { it.withConsents { c -> c.copy(notifications = true) } }
                    }

                    !granted && consented -> {
                        notificationsBlocked.value = true
                        settingsRepository.update { it.withConsents { c -> c.copy(notifications = false) } }
                    }
                }
            }
        }

        private fun updateConsents(transform: (Consents) -> Consents) {
            viewModelScope.launch { settingsRepository.update { it.withConsents(transform) } }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

private fun AppSettings.withConsents(transform: (Consents) -> Consents): AppSettings =
    copy(consents = transform(consents))
