package pl.thelpy.app.lock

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
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.SettingsRepository
import javax.inject.Inject

/** What the lock screen says (T-071). Stress-free wording, no error color in any state. */
internal enum class LockStatus {
    /** The prompt is open or about to open. */
    WAITING,

    /** The prompt was closed without unlocking. */
    CANCELED,

    /** Too many attempts: try again in a moment. */
    LOCKED_OUT,

    /** Biometrics blocked: the screen lock (PIN, pattern, password) still works. */
    LOCKED_OUT_PERMANENT,

    /** The prompt could not be shown or failed for another reason. */
    FAILED,
}

internal sealed interface AppLockUiState {
    /** Settings not read yet: nothing of the app is drawn. */
    data object Loading : AppLockUiState

    data object Unlocked : AppLockUiState

    /** The lock screen covers the app; the app's content is not composed. */
    data class Locked(
        val status: LockStatus,
    ) : AppLockUiState
}

internal sealed interface AppLockEvent {
    /** Activity `onStart`. */
    data object HostStarted : AppLockEvent

    /** Activity `onStop` (also on a configuration change: a near-zero background period never locks). */
    data object HostStopped : AppLockEvent

    /** Activity `onResume`: the prompt opens by itself only while the activity is resumed. */
    data object HostResumed : AppLockEvent

    data object HostPaused : AppLockEvent

    /** "Odblokuj" on the lock screen. */
    data object UnlockClicked : AppLockEvent

    data class AuthFinished(
        val result: AuthResult,
    ) : AppLockEvent
}

internal sealed interface AppLockEffect {
    /** The host shows its [AuthPrompt]. */
    data object ShowPrompt : AppLockEffect
}

/**
 * App lock (T-071, SPEC §12). The lock applies when it is on (`AppSettings.appLockEnabled`, P08/P29) and the onboarding
 * is completed (before that there is no private data and P08 has not been answered yet). Locked on a cold start and
 * after 5 minutes in the background ([AppLock]); the system prompt opens by itself once per lock, "Odblokuj" opens it
 * again. A phone without a screen lock is never locked (P08: "Bez niej Thelpy nie poprosi o odblokowanie").
 */
@HiltViewModel
internal class AppLockViewModel
    @Inject
    constructor(
        private val appLock: AppLock,
        private val authenticator: DeviceAuthenticator,
        settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val required =
            settingsRepository.settings
                .map { it.appLockEnabled && it.onboardingCompleted }
                .distinctUntilChanged()
        private val status = MutableStateFlow(LockStatus.WAITING)
        private val hostResumed = MutableStateFlow(false)
        private val effectChannel = Channel<AppLockEffect>(Channel.BUFFERED)
        private var promptOpen = false

        val effects: Flow<AppLockEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<AppLockUiState> =
            combine(required, appLock.locked, status) { required, locked, status ->
                if (required && locked) AppLockUiState.Locked(status) else AppLockUiState.Unlocked
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppLockUiState.Loading)

        init {
            viewModelScope.launch {
                // Turned off, or not onboarded yet: no pending cold-start lock, so turning the lock on later (P09
                // completion, P29) does not lock the app in front of the patient.
                required.filter { !it }.collect { appLock.unlock() }
            }
            viewModelScope.launch {
                combine(required, appLock.locked, hostResumed) { required, locked, resumed ->
                    required && locked && resumed
                }.distinctUntilChanged()
                    .filter { it }
                    .collect { if (status.value == LockStatus.WAITING && !promptOpen) showPrompt() }
            }
        }

        fun onEvent(event: AppLockEvent) {
            when (event) {
                AppLockEvent.HostStarted -> {
                    appLock.onForeground()
                    // Back from the background: the prompt opens by itself again (a prompt the system closed when the
                    // app went away, a lockout that may have expired).
                    if (!promptOpen) status.value = LockStatus.WAITING
                }

                AppLockEvent.HostStopped -> {
                    appLock.onBackground()
                }

                AppLockEvent.HostResumed -> {
                    hostResumed.value = true
                }

                AppLockEvent.HostPaused -> {
                    hostResumed.value = false
                }

                AppLockEvent.UnlockClicked -> {
                    status.value = LockStatus.WAITING
                    showPrompt()
                }

                is AppLockEvent.AuthFinished -> {
                    onAuthFinished(event.result)
                }
            }
        }

        private fun showPrompt() {
            if (!authenticator.isDeviceSecure()) {
                appLock.unlock()
                return
            }
            promptOpen = true
            effectChannel.trySend(AppLockEffect.ShowPrompt)
        }

        private fun onAuthFinished(result: AuthResult) {
            promptOpen = false
            status.value =
                when (result) {
                    AuthResult.Success, AuthResult.NoDeviceLock -> LockStatus.WAITING
                    AuthResult.Canceled -> LockStatus.CANCELED
                    AuthResult.LockedOut -> LockStatus.LOCKED_OUT
                    AuthResult.LockedOutPermanent -> LockStatus.LOCKED_OUT_PERMANENT
                    AuthResult.Failed -> LockStatus.FAILED
                }
            if (result == AuthResult.Success || result == AuthResult.NoDeviceLock) appLock.unlock()
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
