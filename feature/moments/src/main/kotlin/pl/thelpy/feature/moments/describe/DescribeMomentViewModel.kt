package pl.thelpy.feature.moments.describe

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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.feature.moments.common.MomentTension
import pl.thelpy.feature.moments.common.observeTension
import pl.thelpy.feature.moments.describe.DescribeMomentUiState.Content
import java.time.Clock
import javax.inject.Inject

/**
 * P16: describe a moment. The draft starts from the stored moment (empty for a new one) and is saved with
 * [MomentRepository.describe]; the description and feelings stay on the phone (SPEC §7.1). After the therapy ended
 * (P32) nothing can be changed; only "Wróć" works. With the arousal field test the two sliders come first and are
 * required; their answer is stored with [ArousalTestRepository.answerForMoment] in the same save.
 */
@HiltViewModel
@Suppress("LongParameterList") // One dependency per data source, the clock and the arousal test.
internal class DescribeMomentViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val momentRepository: MomentRepository,
        sensorRepository: SensorRepository,
        configRepository: ConfigRepository,
        private val takeToSession: TakeToSession,
        private val clock: Clock,
        private val arousalTest: ArousalTestRepository,
    ) : ViewModel() {
        /** Route argument of `MomentDescribeRoute(momentId)` (type-safe navigation stores it by property name). */
        private val momentId: String = savedStateHandle.get<String>(MOMENT_ID_KEY).orEmpty()

        private val draft = MutableStateFlow<Draft?>(null)
        private val saving = MutableStateFlow(false)
        private val effects = Channel<DescribeMomentEffect>(Channel.BUFFERED)
        val effect: Flow<DescribeMomentEffect> = effects.receiveAsFlow()

        private val moment: Flow<Moment?> =
            if (momentId.isEmpty()) flowOf(null) else momentRepository.observeMoment(momentId)

        private val tension: Flow<MomentTension?> = sensorRepository.observeTension(moment.map { it?.startedAt })

        /** P32: after the therapy ended the moment can only be read (T-074). */
        private val readOnly: Flow<Boolean> =
            configRepository.config.map { it?.therapyStatus == TherapyStatus.ENDED }.distinctUntilChanged()

        /** The sliders saved for this moment before (arousal field test), read once: the draft starts from them. */
        private val stored: Flow<SurveyResponse?> =
            flow { emit(if (arousalTest.enabled) arousalTest.responseForMoment(momentId) else null) }

        private val readOnlyAndStored: Flow<Pair<Boolean, SurveyResponse?>> =
            combine(readOnly, stored) { readOnly, answer -> readOnly to answer }

        val uiState: StateFlow<DescribeMomentUiState> =
            combine(moment, tension, draft, saving, readOnlyAndStored) { moment, tension, draft, saving, flags ->
                val (readOnly, answer) = flags
                if (moment == null) {
                    DescribeMomentUiState.NotFound
                } else {
                    val current =
                        draft ?: Draft(
                            description = moment.description.orEmpty(),
                            feelings = moment.feelings,
                            takeToSession = moment.takeToSession,
                            arousal = answer?.arousal,
                            valence = answer?.valence,
                        )
                    val startedAt = moment.startedAt.atZone(WARSAW_ZONE)
                    Content(
                        date = startedAt.toLocalDate(),
                        time = startedAt.toLocalTime(),
                        today = clock.today(),
                        source = moment.source,
                        tension = tension,
                        description = current.description,
                        feelings = current.feelings,
                        takeToSession = current.takeToSession,
                        saving = saving,
                        readOnly = readOnly,
                        showSliders = arousalTest.enabled,
                        arousal = current.arousal,
                        valence = current.valence,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DescribeMomentUiState.Loading)

        fun onEvent(event: DescribeMomentEvent) {
            val readOnlyNow = (uiState.value as? Content)?.readOnly == true
            if (readOnlyNow && event != DescribeMomentEvent.Later) return
            when (event) {
                is DescribeMomentEvent.DescriptionChanged -> {
                    editDraft { it.copy(description = event.text.take(DESCRIPTION_LIMIT)) }
                }

                is DescribeMomentEvent.FeelingToggled -> {
                    editDraft { draft ->
                        val feelings =
                            if (event.key in
                                draft.feelings
                            ) {
                                draft.feelings - event.key
                            } else {
                                draft.feelings + event.key
                            }
                        draft.copy(feelings = feelings)
                    }
                }

                is DescribeMomentEvent.ArousalChanged -> {
                    editDraft { it.copy(arousal = event.value) }
                }

                is DescribeMomentEvent.ValenceChanged -> {
                    editDraft { it.copy(valence = event.value) }
                }

                is DescribeMomentEvent.TakeToSessionChanged -> {
                    toggleTakeToSession(event.added)
                }

                DescribeMomentEvent.UndoTakeToSession -> {
                    val content = uiState.value as? Content ?: return
                    editDraft { it.copy(takeToSession = !content.takeToSession) }
                }

                is DescribeMomentEvent.Save -> {
                    save(event.sessionItemLabel)
                }

                DescribeMomentEvent.Later -> {
                    viewModelScope.launch { effects.send(DescribeMomentEffect.Close) }
                }
            }
        }

        private fun editDraft(transform: (Draft) -> Draft) {
            val content = uiState.value as? Content ?: return
            if (content.saving) return
            draft.value =
                transform(
                    Draft(
                        description = content.description,
                        feelings = content.feelings,
                        takeToSession = content.takeToSession,
                        arousal = content.arousal,
                        valence = content.valence,
                    ),
                )
        }

        private fun toggleTakeToSession(added: Boolean) {
            val content = uiState.value as? Content ?: return
            if (content.saving || content.takeToSession == added) return
            editDraft { it.copy(takeToSession = added) }
            viewModelScope.launch { effects.send(DescribeMomentEffect.TakeToSessionToggled(added)) }
        }

        /**
         * Stores the description and, when "Weź na sesję" changed, adds the moment to (or removes it from) the active
         * note cycle. An unchanged toggle leaves the note alone, so re-saving an old moment does not bring it back.
         */
        private fun save(sessionItemLabel: String) {
            val content = uiState.value as? Content ?: return
            if (!content.canSave || content.saving) return
            saving.value = true
            viewModelScope.launch {
                val result =
                    runCatching {
                        if (content.showSliders) saveSliders(content.arousal, content.valence)
                        val wasTaken = momentRepository.observeMoment(momentId).first()?.takeToSession == true
                        momentRepository.describe(
                            id = momentId,
                            description = content.description.trim().takeIf { it.isNotEmpty() },
                            feelings = content.feelings,
                            takeToSession = content.takeToSession,
                        )
                        when {
                            content.takeToSession && !wasTaken -> takeToSession.addMoment(momentId, sessionItemLabel)
                            !content.takeToSession && wasTaken -> takeToSession.removeMoment(momentId)
                            else -> Unit
                        }
                    }
                if (result.isSuccess) {
                    effects.send(DescribeMomentEffect.Close)
                } else {
                    saving.value = false
                    effects.send(DescribeMomentEffect.SaveFailed)
                }
            }
        }

        /** Sliders first in the save; both are set, as [DescribeMomentUiState.Content.canSave] requires. */
        private suspend fun saveSliders(
            arousal: Int?,
            valence: Int?,
        ) {
            if (arousal != null && valence != null) arousalTest.answerForMoment(momentId, arousal, valence)
        }

        private data class Draft(
            val description: String,
            val feelings: Set<String>,
            val takeToSession: Boolean,
            val arousal: Int?,
            val valence: Int?,
        )

        companion object {
            const val MOMENT_ID_KEY: String = "momentId"

            /** Characters of "Co się działo?" (a few sentences; the notes have their own sections). */
            const val DESCRIPTION_LIMIT: Int = 1_000
            private const val STOP_TIMEOUT_MS = 5_000L
        }
    }
