package pl.thelpy.feature.settings.delete

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.thelpy.core.data.repository.SessionRepository
import javax.inject.Inject

/** P31 states (SPEC §5.2 "default, deleting"); [Content.serverFailed] after `DELETE /patient` failed. */
internal sealed interface DeleteDataUiState {
    data class Content(
        val deleting: Boolean = false,
        /**
         * The server could not be reached, so nothing was erased (D-026); the patient may retry or erase this phone
         * only.
         */
        val serverFailed: Boolean = false,
    ) : DeleteDataUiState
}

internal sealed interface DeleteDataEvent {
    /** "Usuń dane" / "Spróbuj ponownie": the server first, then everything on the phone. */
    data object Delete : DeleteDataEvent

    /** "Usuń tylko z telefonu" after a server failure. */
    data object DeleteLocalOnly : DeleteDataEvent
}

/**
 * P31 Usuń wszystkie dane. `SessionRepository.deleteAllData` asks the server first and erases nothing if that fails;
 * on success the session becomes signed out and `:app` replaces the back stack with onboarding, so this ViewModel never
 * navigates (docs/agent/NAVIGATION.md). While deleting, further taps are ignored.
 */
@HiltViewModel
internal class DeleteDataViewModel
    @Inject
    constructor(
        private val sessionRepository: SessionRepository,
    ) : ViewModel() {
        private val state = MutableStateFlow(DeleteDataUiState.Content())

        val uiState: StateFlow<DeleteDataUiState> =
            state.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = state.value,
            )

        fun onEvent(event: DeleteDataEvent) {
            if (state.value.deleting) return
            state.value = DeleteDataUiState.Content(deleting = true)
            // Once started, the deletion finishes even if the screen goes away (no half-erased phone).
            viewModelScope.launch {
                withContext(NonCancellable) {
                    when (event) {
                        DeleteDataEvent.Delete -> {
                            val failed = sessionRepository.deleteAllData().isFailure
                            // On success the screen stays in "deleting" until the app leaves it.
                            if (failed) state.value = DeleteDataUiState.Content(serverFailed = true)
                        }

                        DeleteDataEvent.DeleteLocalOnly -> {
                            sessionRepository.deleteLocalData()
                        }
                    }
                }
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
