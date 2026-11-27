package pl.thelpy.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.app.navigation.TopLevelTab
import pl.thelpy.app.navigation.topLevelTabsFor
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.SettingsRepository
import javax.inject.Inject

/** Root navigation decision (T-030). */
internal enum class AppSession {
    /** No token: onboarding (P01). */
    SIGNED_OUT,

    /** Token present: main graph (Dziś). */
    LINKED,

    /** The server rejected the session: link screen P03 with an explanation (T-045). */
    EXPIRED,

    /** The therapist deleted the account: P03 with its own explanation (D-099). */
    ACCOUNT_DELETED,
}

internal sealed interface AppUiState {
    /** Session not read yet: the splash screen stays. */
    data object Loading : AppUiState

    data class Content(
        val session: AppSession,
        val tabs: List<TopLevelTab>,
        /** `AppSettings.onboardingCompleted` (set on P09, T-043); decides between Dziś and P06 for a stored session. */
        val onboardingCompleted: Boolean = false,
    ) : AppUiState
}

/** Where the app starts (decided once, when session and settings have been read). */
internal enum class AppStart {
    /** No usable session: P01 (or P03 with the expiry explanation, see `ThelpyApp`). */
    ONBOARDING,

    /** Linked, but P06–P09 not completed (the app was closed during the setup): P06. */
    SETUP,

    /** Linked and onboarding completed: Dziś. */
    MAIN,
}

/** The server ended the session (expired or account deleted): P03 with an explanation. */
internal fun AppSession.endedByServer(): Boolean = this == AppSession.EXPIRED || this == AppSession.ACCOUNT_DELETED

internal fun AppUiState.Content.start(): AppStart =
    when {
        session != AppSession.LINKED -> AppStart.ONBOARDING
        onboardingCompleted -> AppStart.MAIN
        else -> AppStart.SETUP
    }

/**
 * Session, onboarding completion and bottom tabs for the whole app; refreshes the config whenever the phone becomes
 * linked.
 */
@HiltViewModel
internal class ThelpyAppViewModel
    @Inject
    constructor(
        sessionRepository: SessionRepository,
        configRepository: ConfigRepository,
        settingsRepository: SettingsRepository,
    ) : ViewModel() {
        val uiState: StateFlow<AppUiState> =
            combine(
                sessionRepository.state,
                configRepository.widgets,
                settingsRepository.settings.map { it.onboardingCompleted }.distinctUntilChanged(),
            ) { session, widgets, onboardingCompleted ->
                AppUiState.Content(
                    session = session.toAppSession(),
                    tabs = topLevelTabsFor(widgets),
                    onboardingCompleted = onboardingCompleted,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppUiState.Loading)

        init {
            viewModelScope.launch {
                sessionRepository.state
                    .map { it is SessionState.Linked }
                    .distinctUntilChanged()
                    .filter { linked -> linked }
                    // Offline: the cached config (Room) keeps driving the tabs; the failure is not shown here.
                    .collect { configRepository.refresh() }
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

private fun SessionState.toAppSession(): AppSession =
    when (this) {
        SessionState.SignedOut -> AppSession.SIGNED_OUT
        is SessionState.Linked -> AppSession.LINKED
        SessionState.Expired -> AppSession.EXPIRED
        SessionState.AccountDeleted -> AppSession.ACCOUNT_DELETED
    }
