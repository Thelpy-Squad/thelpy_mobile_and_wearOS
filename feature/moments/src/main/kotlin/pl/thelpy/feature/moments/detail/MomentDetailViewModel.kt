package pl.thelpy.feature.moments.detail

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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.feature.moments.common.MomentTension
import pl.thelpy.feature.moments.common.observeTension
import pl.thelpy.feature.moments.detail.MomentDetailUiState.Content
import java.time.Clock
import javax.inject.Inject

/**
 * P18: one moment with its tension chart, description and feelings (all local). "Weź na sesję" is saved at once;
 * "Usuń" removes the moment after a confirmation, which also takes it out of its bucket count (SPEC §7.1). After the
 * therapy ended (P32) the moment is shown read-only and every action is ignored.
 */
@HiltViewModel
internal class MomentDetailViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val momentRepository: MomentRepository,
        sensorRepository: SensorRepository,
        private val takeToSession: TakeToSession,
        configRepository: ConfigRepository,
        private val clock: Clock,
    ) : ViewModel() {
        /** Route argument of `MomentDetailRoute(momentId)`. */
        private val momentId: String = savedStateHandle.get<String>(MOMENT_ID_KEY).orEmpty()

        private val confirmingDelete = MutableStateFlow(false)
        private val busy = MutableStateFlow(false)

        /** Set before deleting, so the screen does not flash "not found" while it closes. */
        private val deleted = MutableStateFlow(false)
        private val effects = Channel<MomentDetailEffect>(Channel.BUFFERED)
        val effect: Flow<MomentDetailEffect> = effects.receiveAsFlow()

        private val moment: Flow<Moment?> =
            if (momentId.isEmpty()) flowOf(null) else momentRepository.observeMoment(momentId)

        private val tension: Flow<MomentTension?> = sensorRepository.observeTension(moment.map { it?.startedAt })

        /** P32: after the therapy ended the patient's data is read-only (T-074). */
        private val readOnly: Flow<Boolean> =
            configRepository.config.map { it?.therapyStatus == TherapyStatus.ENDED }.distinctUntilChanged()

        private val actionState: Flow<Pair<Boolean, Boolean>> = combine(confirmingDelete, busy, ::Pair)

        val uiState: StateFlow<MomentDetailUiState> =
            combine(
                moment,
                tension,
                actionState,
                deleted,
                readOnly,
            ) { moment, tension, (confirming, busy), deleted, readOnly ->
                if (deleted) {
                    MomentDetailUiState.Loading
                } else if (moment == null) {
                    MomentDetailUiState.NotFound
                } else {
                    val startedAt = moment.startedAt.atZone(WARSAW_ZONE)
                    Content(
                        date = startedAt.toLocalDate(),
                        time = startedAt.toLocalTime(),
                        today = clock.today(),
                        source = moment.source,
                        tension = tension,
                        description = moment.description,
                        feelings = moment.feelings,
                        takeToSession = moment.takeToSession,
                        described = moment.status == MomentStatus.DESCRIBED,
                        confirmingDelete = confirming && !readOnly,
                        busy = busy,
                        readOnly = readOnly,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MomentDetailUiState.Loading)

        fun onEvent(event: MomentDetailEvent) {
            val content = uiState.value as? Content ?: return
            if (content.busy || content.readOnly) return
            when (event) {
                MomentDetailEvent.Edit -> {
                    viewModelScope.launch { effects.send(MomentDetailEffect.OpenEdit(momentId)) }
                }

                is MomentDetailEvent.TakeToSessionChanged -> {
                    setTakeToSession(content, event.added, event.sessionItemLabel)
                }

                MomentDetailEvent.DeleteRequested -> {
                    confirmingDelete.value = true
                }

                MomentDetailEvent.DeleteDismissed -> {
                    confirmingDelete.value = false
                }

                MomentDetailEvent.DeleteConfirmed -> {
                    delete()
                }
            }
        }

        /**
         * Same save as P16 (a moment taken to the session counts as described there too): the flag on the moment and
         * the item in the active note cycle ([TakeToSession], T-051) change together.
         */
        private fun setTakeToSession(
            content: Content,
            added: Boolean,
            sessionItemLabel: String,
        ) {
            if (added == content.takeToSession) return
            perform {
                momentRepository.describe(momentId, content.description, content.feelings, takeToSession = added)
                if (added) {
                    takeToSession.addMoment(momentId, sessionItemLabel)
                } else {
                    takeToSession.removeMoment(momentId)
                }
            }
        }

        private fun delete() {
            confirmingDelete.value = false
            deleted.value = true
            viewModelScope.launch {
                val result = runCatching { momentRepository.delete(momentId) }
                if (result.isSuccess) {
                    effects.send(MomentDetailEffect.Deleted)
                } else {
                    deleted.value = false
                    effects.send(MomentDetailEffect.ActionFailed)
                }
            }
        }

        private fun perform(action: suspend () -> Unit) {
            busy.value = true
            viewModelScope.launch {
                val result = runCatching { action() }
                busy.value = false
                if (result.isFailure) effects.send(MomentDetailEffect.ActionFailed)
            }
        }

        companion object {
            const val MOMENT_ID_KEY: String = "momentId"
            private const val STOP_TIMEOUT_MS = 5_000L
        }
    }
