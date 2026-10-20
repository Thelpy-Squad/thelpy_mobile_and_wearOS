package pl.thelpy.core.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Minimal ViewModel following the CLAUDE.md screen pattern; exercises the test infrastructure only. */
internal class SampleCounterViewModel(
    private val source: MutableStateFlow<Int?>,
) : ViewModel() {
    sealed interface UiState {
        data object Loading : UiState

        data class Content(
            val count: Int,
        ) : UiState
    }

    sealed interface Event {
        data object Increment : Event
    }

    sealed interface Effect {
        data class Reached(
            val count: Int,
        ) : Effect
    }

    private val effects = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = effects.receiveAsFlow()

    val uiState: StateFlow<UiState> =
        source
            .map { count -> if (count == null) UiState.Loading else UiState.Content(count) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun onEvent(event: Event) {
        when (event) {
            Event.Increment -> {
                viewModelScope.launch {
                    val next = (source.value ?: 0) + 1
                    source.value = next
                    if (next == TARGET) effects.send(Effect.Reached(next))
                }
            }
        }
    }

    companion object {
        const val TARGET = 2
    }
}
