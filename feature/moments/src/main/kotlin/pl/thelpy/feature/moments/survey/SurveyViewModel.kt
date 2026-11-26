package pl.thelpy.feature.moments.survey

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.feature.moments.survey.SurveyUiState.Content
import javax.inject.Inject

/**
 * Arousal field test: answers the random survey of a notification. Nothing is stored until both sliders are set and
 * "Zapisz" is pressed; "Nie teraz" leaves without a row change. With the test off, or for an unknown id, the survey is
 * [SurveyUiState.NotFound].
 */
@HiltViewModel
internal class SurveyViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val arousalTest: ArousalTestRepository,
    ) : ViewModel() {
        /** Route argument of `SurveyRoute(surveyId)` (type-safe navigation stores it by property name). */
        private val surveyId: String = savedStateHandle.get<String>(SURVEY_ID_KEY).orEmpty()

        /** Sliders the patient moved; `null` until the first move, then the stored values are not shown any more. */
        private val edited = MutableStateFlow<Draft?>(null)
        private val saving = MutableStateFlow(false)
        private val effects = Channel<SurveyEffect>(Channel.BUFFERED)
        val effect: Flow<SurveyEffect> = effects.receiveAsFlow()

        val uiState: StateFlow<SurveyUiState> =
            combine(arousalTest.observeResponse(surveyId), edited, saving) { response, edited, saving ->
                if (response == null || !arousalTest.enabled) {
                    SurveyUiState.NotFound
                } else {
                    val current = edited ?: Draft(response.arousal, response.valence)
                    Content(
                        arousal = current.arousal,
                        valence = current.valence,
                        alreadyAnswered = response.answeredAt != null,
                        saving = saving,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SurveyUiState.Loading)

        fun onEvent(event: SurveyEvent) {
            when (event) {
                is SurveyEvent.ArousalChanged -> editSliders { it.copy(arousal = event.value) }
                is SurveyEvent.ValenceChanged -> editSliders { it.copy(valence = event.value) }
                SurveyEvent.Save -> save()
                SurveyEvent.Close -> viewModelScope.launch { effects.send(SurveyEffect.Close) }
            }
        }

        private fun editSliders(transform: (Draft) -> Draft) {
            val content = uiState.value as? Content ?: return
            if (content.saving) return
            edited.value = transform(Draft(content.arousal, content.valence))
        }

        private fun save() {
            val content = uiState.value as? Content ?: return
            val arousal = content.arousal
            val valence = content.valence
            if (content.saving || arousal == null || valence == null) return
            saving.value = true
            viewModelScope.launch {
                val result = runCatching { arousalTest.answer(surveyId, arousal, valence) }
                if (result.isSuccess) {
                    effects.send(SurveyEffect.Close)
                } else {
                    saving.value = false
                }
            }
        }

        private data class Draft(
            val arousal: Int?,
            val valence: Int?,
        )

        companion object {
            const val SURVEY_ID_KEY: String = "surveyId"
            private const val STOP_TIMEOUT_MS = 5_000L
        }
    }
