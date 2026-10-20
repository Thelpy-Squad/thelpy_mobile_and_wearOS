package pl.thelpy.feature.help

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.HelplineRepository
import pl.thelpy.core.model.Helpline
import javax.inject.Inject

/** State of P28 Pomoc w kryzysie. */
internal sealed interface HelpUiState {
    data object Loading : HelpUiState

    /** [helplines] with the emphasized number (112) first, then by `order`. */
    data class Content(
        val helplines: List<Helpline>,
    ) : HelpUiState

    /** The list could not be read: the screen still shows the emergency number 112 from its own resources. */
    data object Error : HelpUiState
}

internal sealed interface HelpEvent {
    data object Back : HelpEvent

    data class Call(
        val number: String,
    ) : HelpEvent

    data class OpenChat(
        val helpline: Helpline,
    ) : HelpEvent
}

internal sealed interface HelpEffect {
    /** Open the dialer with [number] (`ACTION_DIAL`, no call permission). */
    data class Dial(
        val number: String,
    ) : HelpEffect

    /** Open [url] in the browser. */
    data class OpenUrl(
        val url: String,
    ) : HelpEffect
}

/**
 * P28. Helplines come from [HelplineRepository]: the cached config or the bundled SPEC §9.4 list, so the screen works
 * offline and without a session. Nothing here touches the network.
 */
@HiltViewModel
internal class HelpViewModel
    @Inject
    constructor(
        helplineRepository: HelplineRepository,
    ) : ViewModel() {
        private val effectChannel = Channel<HelpEffect>(Channel.BUFFERED)

        val effects: Flow<HelpEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<HelpUiState> =
            helplineRepository.helplines
                .map { helplines ->
                    if (helplines.isEmpty()) {
                        HelpUiState.Error
                    } else {
                        HelpUiState.Content(helplines.sortedWith(EMERGENCY_FIRST))
                    }
                }.catch { emit(HelpUiState.Error) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HelpUiState.Loading)

        fun onEvent(event: HelpEvent) {
            val effect =
                when (event) {
                    is HelpEvent.Call -> {
                        HelpEffect.Dial(event.number)
                    }

                    is HelpEvent.OpenChat -> {
                        event.helpline.chatUrl
                            ?.takeIf(::isWebUrl)
                            ?.let(HelpEffect::OpenUrl)
                    }

                    HelpEvent.Back -> {
                        null
                    }
                } ?: return
            viewModelScope.launch { effectChannel.send(effect) }
        }

        /** Chat links come from the therapist's config; only web pages are opened. */
        private fun isWebUrl(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            val EMERGENCY_FIRST: Comparator<Helpline> =
                compareByDescending<Helpline> { it.emphasized }.thenBy { it.order }
        }
    }
