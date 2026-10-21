package pl.thelpy.feature.settings.datasent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.thelpy.core.data.repository.SentDataRepository
import pl.thelpy.core.data.repository.SentDataSummary
import javax.inject.Inject

/** P30 states. The three explanatory sections are fixed copy (SPEC §6); only the history is data. */
internal sealed interface DataSentUiState {
    data object Loading : DataSentUiState

    data class Content(
        /** What already left this phone: counts only, never content. */
        val sent: SentDataSummary,
    ) : DataSentUiState
}

/** P30 Co jest wysyłane: what stays on the phone, what goes to the server, when the therapist sees it. */
@HiltViewModel
internal class DataSentViewModel
    @Inject
    constructor(
        sentDataRepository: SentDataRepository,
    ) : ViewModel() {
        val uiState: StateFlow<DataSentUiState> =
            sentDataRepository.summary
                .map<SentDataSummary, DataSentUiState> { DataSentUiState.Content(it) }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = DataSentUiState.Loading,
                )

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
