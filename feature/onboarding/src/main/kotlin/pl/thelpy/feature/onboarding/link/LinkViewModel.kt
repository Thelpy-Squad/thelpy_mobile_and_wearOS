package pl.thelpy.feature.onboarding.link

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.SessionRepository
import javax.inject.Inject

/** Length of a link code (SPEC §9.2, `K7M4QX`). */
internal const val LINK_CODE_LENGTH: Int = 6

/** P03 states (SPEC §5.2): empty / filled / invalid / expired are [Editing], loading is [Linking]. */
internal sealed interface LinkUiState {
    /** Uppercase alphanumeric, at most [LINK_CODE_LENGTH] characters. */
    val code: String

    /** P03 was opened because the server ended the session (T-045): explain it, private data stayed on the phone. */
    val sessionExpired: Boolean

    data class Editing(
        override val code: String,
        val error: LinkError? = null,
        override val sessionExpired: Boolean = false,
    ) : LinkUiState

    data class Linking(
        override val code: String,
        override val sessionExpired: Boolean = false,
    ) : LinkUiState
}

/** "Połącz" is enabled with a complete code while no request is running (also to retry after an error). */
internal val LinkUiState.canSubmit: Boolean
    get() = this is LinkUiState.Editing && code.length == LINK_CODE_LENGTH

/** Why linking failed; each maps to a Polish message (SPEC §6). */
internal enum class LinkError {
    /** `404 INVALID_CODE`: "Ten kod nie działa. Sprawdź go z terapeutą." */
    InvalidCode,

    /** `410 EXPIRED_CODE`: "Kod wygasł. Poproś o nowy na sesji." */
    ExpiredCode,

    /** `429 RATE_LIMITED`. */
    RateLimited,

    /** No connection, timeout, 5xx or anything unexpected: "Nie udało się połączyć. Spróbuj ponownie za chwilę." */
    Connection,
}

internal sealed interface LinkEvent {
    data class CodeChanged(
        val code: String,
    ) : LinkEvent

    data object Submit : LinkEvent
}

internal sealed interface LinkEffect {
    /** The phone is linked: continue to P05. */
    data object Linked : LinkEffect
}

/**
 * P03: links the phone with the therapist's code (`SessionRepository.link`). Also the landing screen after an expired
 * session (`LinkRoute(sessionExpired = true)`, T-045); linking again keeps every local note, rating and moment.
 */
@HiltViewModel
internal class LinkViewModel
    @Inject
    constructor(
        private val sessionRepository: SessionRepository,
        private val savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        /** The `LinkRoute.sessionExpired` argument (type-safe routes store arguments under their property names). */
        private val sessionExpired: Boolean = savedStateHandle[KEY_SESSION_EXPIRED] ?: false

        // One state object, so a change of code and error is a single emission. The code is also written to the
        // SavedStateHandle to survive process death; the error and the request do not need to.
        private val state =
            MutableStateFlow<LinkUiState>(
                LinkUiState.Editing(code = savedStateHandle[KEY_CODE] ?: "", sessionExpired = sessionExpired),
            )

        private val effectChannel = Channel<LinkEffect>(Channel.BUFFERED)
        val effects: Flow<LinkEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<LinkUiState> =
            state.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = state.value,
            )

        fun onEvent(event: LinkEvent) {
            when (event) {
                is LinkEvent.CodeChanged -> onCodeChanged(event.code)
                LinkEvent.Submit -> submit()
            }
        }

        private fun onCodeChanged(input: String) {
            val current = state.value
            if (current is LinkUiState.Linking) return
            val sanitized = sanitizeLinkCode(input)
            if (sanitized == current.code) return
            savedStateHandle[KEY_CODE] = sanitized
            // A changed code is a new attempt: the message about the previous one no longer applies.
            state.value = LinkUiState.Editing(sanitized, sessionExpired = sessionExpired)
        }

        private fun submit() {
            val current = state.value
            if (!current.canSubmit) return
            val code = current.code
            state.value = LinkUiState.Linking(code, sessionExpired)
            viewModelScope.launch {
                sessionRepository
                    .link(code)
                    .onSuccess {
                        // Stays in Linking: the screen is left right away, the button must not flash enabled.
                        effectChannel.send(LinkEffect.Linked)
                    }.onFailure { failure ->
                        state.value = LinkUiState.Editing(code, failure.toLinkError(), sessionExpired)
                    }
            }
        }

        private companion object {
            const val KEY_CODE = "code"
            const val KEY_SESSION_EXPIRED = "sessionExpired"
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

/** Uppercase ASCII letters and digits only, at most [LINK_CODE_LENGTH] (the code is shown as `K7M-4QX`). */
internal fun sanitizeLinkCode(input: String): String =
    input
        .uppercase()
        .filter { it in 'A'..'Z' || it in '0'..'9' }
        .take(LINK_CODE_LENGTH)

internal fun Throwable.toLinkError(): LinkError =
    when (this) {
        is AppError.InvalidCode -> LinkError.InvalidCode
        is AppError.ExpiredCode -> LinkError.ExpiredCode
        is AppError.Server -> if (status == HTTP_TOO_MANY_REQUESTS) LinkError.RateLimited else LinkError.Connection
        else -> LinkError.Connection
    }

private const val HTTP_TOO_MANY_REQUESTS = 429
