package pl.thelpy.feature.moments.describe

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Moment
import pl.thelpy.feature.moments.common.TensionSeries
import pl.thelpy.feature.moments.describe.DescribeMomentUiState.Content
import java.time.Clock
import javax.inject.Inject

/**
 * P16: describe a moment. The draft starts from the stored moment (empty for a new one) and is saved with
 * [MomentRepository.describe]; the description and feelings stay on the phone (SPEC §7.1).
 */
@HiltViewModel
internal class DescribeMomentViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val momentRepository: MomentRepository,
        sensorRepository: SensorRepository,
        private val takeToSession: TakeToSession,
        private val clock: Clock,
    ) : ViewModel() {
        /** Route argument of `MomentDescribeRoute(momentId)` (type-safe navigation stores it by property name). */
        private val momentId: String = savedStateHandle.get<String>(MOMENT_ID_KEY).orEmpty()

        private val draft = MutableStateFlow<Draft?>(null)
        private val saving = MutableStateFlow(false)
        private val effects = Channel<DescribeMomentEffect>(Channel.BUFFERED)
        val effect: Flow<DescribeMomentEffect> = effects.receiveAsFlow()

        private val moment: Flow<Moment?> =
            if (momentId.isEmpty()) flowOf(null) else momentRepository.observeMoment(momentId)

        @OptIn(ExperimentalCoroutinesApi::class)
        private val tension: Flow<List<Float>?> =
            moment
                .map { it?.startedAt }
                .distinctUntilChanged()
                .flatMapLatest { startedAt ->
                    if (startedAt == null) {
                        flowOf(null)
                    } else {
                        combine(
                            sensorRepository.observeWindows(TensionSeries.from(startedAt), TensionSeries.to(startedAt)),
                            sensorRepository.latestBaseline,
                        ) { windows, baseline -> TensionSeries.build(windows, baseline, startedAt) }
                    }
                }

        val uiState: StateFlow<DescribeMomentUiState> =
            combine(moment, tension, draft, saving) { moment, tension, draft, saving ->
                if (moment == null) {
                    DescribeMomentUiState.NotFound
                } else {
                    val current = draft ?: Draft(moment.description.orEmpty(), moment.feelings, moment.takeToSession)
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
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DescribeMomentUiState.Loading)

        fun onEvent(event: DescribeMomentEvent) {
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
            draft.value = transform(Draft(content.description, content.feelings, content.takeToSession))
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

        private data class Draft(
            val description: String,
            val feelings: Set<String>,
            val takeToSession: Boolean,
        )

        companion object {
            const val MOMENT_ID_KEY: String = "momentId"

            /** Characters of "Co się działo?" (a few sentences; the notes have their own sections). */
            const val DESCRIPTION_LIMIT: Int = 1_000
            private const val STOP_TIMEOUT_MS = 5_000L
        }
    }
