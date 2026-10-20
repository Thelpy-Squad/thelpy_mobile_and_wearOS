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
import javax.inject.Inject

/** Root navigation decision (T-030). */
internal enum class AppSession {
    /** No token: onboarding (P01). */
    SIGNED_OUT,

    /** Token present: main graph (Dziś). */
    LINKED,

    /** The server rejected the session: link screen P03 with an explanation (T-045). */
    EXPIRED,
}

internal sealed interface AppUiState {
    /** Session not read yet: the splash screen stays. */
    data object Loading : AppUiState

    data class Content(
        val session: AppSession,
        val tabs: List<TopLevelTab>,
    ) : AppUiState
}

/** Session and bottom tabs for the whole app; refreshes the config whenever the phone becomes linked. */
@HiltViewModel
internal class ThelpyAppViewModel
    @Inject
    constructor(
        sessionRepository: SessionRepository,
        configRepository: ConfigRepository,
    ) : ViewModel() {
        val uiState: StateFlow<AppUiState> =
            combine(sessionRepository.state, configRepository.widgets) { session, widgets ->
                AppUiState.Content(session = session.toAppSession(), tabs = topLevelTabsFor(widgets))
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
    }
