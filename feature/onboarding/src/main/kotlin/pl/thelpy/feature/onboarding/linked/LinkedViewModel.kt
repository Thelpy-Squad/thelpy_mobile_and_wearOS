package pl.thelpy.feature.onboarding.linked

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.WidgetType
import javax.inject.Inject

/** P05 states. The config is fetched right after linking, so it may still be on its way. */
internal sealed interface LinkedUiState {
    data object Loading : LinkedUiState

    data class Content(
        val therapistName: String,
        /** Pilot widgets the therapist enabled, in server order; unknown and reserved types are left out. */
        val widgets: List<WidgetType>,
    ) : LinkedUiState

    /** The config could not be fetched; the patient can retry or continue (the app refreshes it later). */
    data object Error : LinkedUiState
}

internal sealed interface LinkedEvent {
    data object Retry : LinkedEvent
}

/** Widgets P05 describes (SPEC §1 "Pilot widgets"); reserved types (INSIGHT, …) have no UI in the MVP. */
internal val DescribedWidgets: Set<WidgetType> =
    setOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES)

/** P05 Połączono: therapist and enabled widgets from the cached config, fetched if not cached yet. */
@HiltViewModel
internal class LinkedViewModel
    @Inject
    constructor(
        private val configRepository: ConfigRepository,
    ) : ViewModel() {
        private val refreshing = MutableStateFlow(false)
        private val refreshFailed = MutableStateFlow(false)

        val uiState: StateFlow<LinkedUiState> =
            combine(configRepository.config, refreshFailed) { config, failed ->
                when {
                    config != null -> config.toContent()
                    failed -> LinkedUiState.Error
                    else -> LinkedUiState.Loading
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = LinkedUiState.Loading,
            )

        init {
            // `:app` also refreshes when the session becomes linked; fetching only without a cache avoids a double call
            // in the common case and still covers a failed or slow app-level refresh.
            viewModelScope.launch {
                if (configRepository.config.first() == null) refresh()
            }
        }

        fun onEvent(event: LinkedEvent) {
            when (event) {
                LinkedEvent.Retry -> refresh()
            }
        }

        private fun refresh() {
            if (refreshing.value) return
            refreshing.value = true
            refreshFailed.value = false
            viewModelScope.launch {
                refreshFailed.value = configRepository.refresh().isFailure
                refreshing.value = false
            }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

private fun PatientConfig.toContent(): LinkedUiState.Content =
    LinkedUiState.Content(
        therapistName = therapistName,
        widgets = widgets.filter { it in DescribedWidgets },
    )
