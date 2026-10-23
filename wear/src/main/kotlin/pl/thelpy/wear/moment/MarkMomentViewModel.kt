package pl.thelpy.wear.moment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * [MarkMomentActivity]: marks one moment when created (send → haptic, [MarkMoment]), then shows "Zapisano moment"
 * for [CONFIRMATION_MILLIS] and asks the activity to finish. Lives across configuration changes, so one tap is one
 * mark.
 */
@HiltViewModel
internal class MarkMomentViewModel
    @Inject
    constructor(
        private val markMoment: MarkMoment,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow<MarkMomentUiState>(MarkMomentUiState.Saving)
        val state: StateFlow<MarkMomentUiState> = mutableState.asStateFlow()

        private val effectChannel = Channel<MarkMomentEffect>(Channel.BUFFERED)
        val effects: Flow<MarkMomentEffect> = effectChannel.receiveAsFlow()

        init {
            viewModelScope.launch {
                markMoment()
                // Sent or queued for the next flush: the mark is stored either way, so it is always confirmed.
                mutableState.value = MarkMomentUiState.Saved
                delay(CONFIRMATION_MILLIS)
                effectChannel.send(MarkMomentEffect.Finish)
            }
        }

        companion object {
            /** How long "Zapisano moment" stays on screen. */
            const val CONFIRMATION_MILLIS: Long = 2_000
        }
    }

internal sealed interface MarkMomentUiState {
    /** Storing / sending the mark: nothing visible yet (translucent window over the tile). */
    data object Saving : MarkMomentUiState

    /** The mark is stored (sent or queued): "Zapisano moment". */
    data object Saved : MarkMomentUiState
}

internal sealed interface MarkMomentEffect {
    data object Finish : MarkMomentEffect
}
