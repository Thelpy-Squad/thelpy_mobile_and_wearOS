package pl.thelpy.feature.onboarding.watch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import pl.thelpy.core.data.repository.WatchRepository
import pl.thelpy.core.model.WatchConnection
import javax.inject.Inject

/** P06 states (SPEC §5.2): searching, connected (model name), no watch. */
internal sealed interface WatchUiState {
    data object Searching : WatchUiState

    data class Connected(
        val modelName: String,
    ) : WatchUiState

    /** No watch reported within [WatchViewModel.SEARCH_TIMEOUT_MS]; the patient can skip or search again. */
    data object NotFound : WatchUiState
}

internal sealed interface WatchEvent {
    data object SearchAgain : WatchEvent
}

/**
 * P06 Połącz zegarek. The connection comes from [WatchRepository] (Wearable Data Layer in remote, simulator in mock);
 * pairing itself happens in the watch vendor's app, so the screen only explains the steps and waits.
 */
@HiltViewModel
internal class WatchViewModel
    @Inject
    constructor(
        watchRepository: WatchRepository,
    ) : ViewModel() {
        private val searchAttempt = MutableStateFlow(0)

        @OptIn(ExperimentalCoroutinesApi::class)
        private val searchTimedOut =
            searchAttempt.flatMapLatest {
                flow {
                    emit(false)
                    delay(SEARCH_TIMEOUT_MS)
                    emit(true)
                }
            }

        val uiState: StateFlow<WatchUiState> =
            combine(watchRepository.connection, searchTimedOut) { connection, timedOut ->
                when {
                    connection is WatchConnection.Connected -> WatchUiState.Connected(connection.modelName)
                    timedOut -> WatchUiState.NotFound
                    else -> WatchUiState.Searching
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = WatchUiState.Searching,
            )

        fun onEvent(event: WatchEvent) {
            when (event) {
                WatchEvent.SearchAgain -> searchAttempt.update { it + 1 }
            }
        }

        companion object {
            /** How long P06 shows "Szukamy zegarka…" before offering the no-watch state. */
            const val SEARCH_TIMEOUT_MS: Long = 15_000L
            private const val STOP_TIMEOUT_MS = 5_000L
        }
    }
