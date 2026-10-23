package pl.thelpy.feature.settings.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WatchStatus
import pl.thelpy.core.model.WidgetType
import javax.inject.Inject

/**
 * P29 Profil i prywatność: the therapist's configuration (read-only), the consents of P07, the watch data toggle
 * ("Dane z czujników": without it the phone stores no watch data, T-073) and the app lock of P08. Every change is
 * stored at once in `AppSettings`; reminders, ingestion and the moment-counter upload react to the stored values.
 */
@HiltViewModel
internal class ProfileViewModel
    @Inject
    constructor(
        configRepository: ConfigRepository,
        watchRepository: WatchRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val notificationsBlocked = MutableStateFlow(false)
        private val deviceLockSet = MutableStateFlow(true)

        val uiState: StateFlow<ProfileUiState> =
            combine(
                configRepository.config,
                settingsRepository.settings,
                watchRepository.status,
                notificationsBlocked,
                deviceLockSet,
            ) { config, settings, watch, blocked, lockSet ->
                content(config, settings, watch, blocked, lockSet)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = ProfileUiState.Loading,
            )

        fun onEvent(event: ProfileEvent) {
            when (event) {
                is ProfileEvent.NotificationPermissionResult -> {
                    notificationsBlocked.value = !event.granted
                    updateConsents { it.copy(notifications = event.granted) }
                }

                is ProfileEvent.NotificationPermissionChecked -> {
                    onPermissionChecked(event.granted)
                }

                ProfileEvent.NotificationsOff -> {
                    notificationsBlocked.value = false
                    updateConsents { it.copy(notifications = false) }
                }

                is ProfileEvent.SensorDataChanged -> {
                    updateConsents { it.copy(sensorData = event.enabled) }
                }

                is ProfileEvent.MomentCountersChanged -> {
                    updateConsents { it.copy(momentCounters = event.enabled) }
                }

                is ProfileEvent.AppLockChanged -> {
                    viewModelScope.launch { settingsRepository.update { it.copy(appLockEnabled = event.enabled) } }
                }

                is ProfileEvent.DeviceLockChecked -> {
                    deviceLockSet.value = event.set
                }
            }
        }

        /** Same rules as P07: allowed again after a visit to the settings → on; revoked while on → off, explained. */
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

/** Pilot widgets in the order of P05/Dziś; reserved and unknown types are never shown. */
private val SHOWN_WIDGETS =
    listOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES)

private fun content(
    config: PatientConfig?,
    settings: AppSettings,
    watch: WatchStatus,
    notificationsBlocked: Boolean,
    deviceLockSet: Boolean,
): ProfileUiState.Content =
    ProfileUiState.Content(
        therapistName = config?.therapistName,
        alias = config?.alias,
        therapyEnded = config?.therapyStatus == TherapyStatus.ENDED,
        widgets = SHOWN_WIDGETS.filter { config != null && it in config.widgets },
        consents = settings.consents,
        notificationsBlocked = notificationsBlocked,
        watchModel =
            when (watch) {
                is WatchStatus.Connected -> watch.modelName
                is WatchStatus.Stale -> watch.modelName
                WatchStatus.Disconnected -> null
            },
        watchStale = watch is WatchStatus.Stale && settings.consents.sensorData,
        appLockEnabled = settings.appLockEnabled,
        deviceLockSet = deviceLockSet,
    )

private fun AppSettings.withConsents(transform: (Consents) -> Consents): AppSettings =
    copy(consents = transform(consents))
