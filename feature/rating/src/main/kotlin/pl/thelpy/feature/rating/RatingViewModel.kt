package pl.thelpy.feature.rating

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.TakeToSession
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * Rating flow P11–P13, scoped to the `RatingGraph` back stack entry so the three steps share one draft.
 *
 * One rating per day: the flow rates the day it was opened on and starts from that day's stored rating, if any, so
 * the patient can change it until midnight. Ratings are local only (RatingRepository has no network path). After the
 * therapy ended (P32) the flow is read-only: every event is ignored.
 */
@HiltViewModel
internal class RatingViewModel
    @Inject
    constructor(
        private val ratingRepository: RatingRepository,
        configRepository: ConfigRepository,
        private val takeToSession: TakeToSession,
        clock: Clock,
    ) : ViewModel() {
        private val date: LocalDate = clock.today()

        /** `null` until the stored rating of [date] has been read. */
        private val draft: MutableStateFlow<Draft?> = MutableStateFlow(null)

        private val effects = Channel<RatingEffect>(Channel.BUFFERED)
        val effect: Flow<RatingEffect> = effects.receiveAsFlow()

        /** The last "Weź na sesję" change, for "Cofnij". */
        private var lastTakeToSession: RatingEvent.TakeFeelingsToSession? = null

        private val notesEnabled: Flow<Boolean> =
            configRepository.widgets.map { WidgetType.NOTES in it }.distinctUntilChanged()

        /** P32: after the therapy ended nothing is rated or changed (T-074); read eagerly for the event guard. */
        private val readOnly: StateFlow<Boolean> =
            configRepository.config
                .map { it?.therapyStatus == TherapyStatus.ENDED }
                .stateIn(viewModelScope, SharingStarted.Eagerly, false)

        val uiState: StateFlow<RatingUiState> =
            combine(
                draft,
                ratingRepository.observeRatings(date.minusDays(WEEK_DAYS - 1L), date),
                notesEnabled,
                takeToSession.feelingsInActiveNote,
                readOnly,
            ) { current, ratings, notesEnabled, feelingsInNote, readOnly ->
                if (current == null) {
                    RatingUiState.Loading
                } else {
                    val byDate = ratings.associateBy { it.date }
                    RatingUiState.Content(
                        date = date,
                        feelingRows = RatingFeelingRows,
                        selectedFeelings = current.feelings,
                        face = current.face,
                        week =
                            (WEEK_DAYS - 1 downTo 0).map { back ->
                                val day = date.minusDays(back.toLong())
                                RatingDay(day, byDate[day]?.face)
                            },
                        saving = current.saving,
                        notesEnabled = notesEnabled,
                        feelingsInNote = feelingsInNote,
                        readOnly = readOnly,
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RatingUiState.Loading)

        init {
            viewModelScope.launch {
                val stored = ratingRepository.observeRating(date).first()
                draft.value = Draft(feelings = stored?.feelings.orEmpty(), face = stored?.face)
            }
        }

        fun onEvent(event: RatingEvent) {
            if (readOnly.value) return
            when (event) {
                is RatingEvent.ToggleFeeling -> {
                    draft.update { current ->
                        current?.copy(
                            feelings =
                                if (event.key in current.feelings) {
                                    current.feelings - event.key
                                } else {
                                    current.feelings + event.key
                                },
                        )
                    }
                }

                is RatingEvent.SelectFace -> {
                    if (event.face in Rating.FACE_RANGE) draft.update { it?.copy(face = event.face) }
                }

                RatingEvent.Save -> {
                    save()
                }

                is RatingEvent.TakeFeelingsToSession -> {
                    lastTakeToSession = event
                    viewModelScope.launch {
                        applyTakeToSession(event)
                        effects.send(RatingEffect.FeelingsTakenToSession(event.added))
                    }
                }

                RatingEvent.UndoTakeFeelingsToSession -> {
                    val last = lastTakeToSession ?: return
                    lastTakeToSession = null
                    viewModelScope.launch { applyTakeToSession(last.copy(added = !last.added)) }
                }
            }
        }

        private suspend fun applyTakeToSession(event: RatingEvent.TakeFeelingsToSession) {
            if (event.added) {
                takeToSession.addFeelings(event.labels)
            } else {
                takeToSession.removeFeelings(event.labels.keys)
            }
        }

        private fun save() {
            // Read the draft, not uiState: uiState only updates while someone collects it.
            draft.value?.takeIf { it.canSave }?.let(::store)
        }

        private fun store(current: Draft) {
            val face = current.face ?: return
            draft.value = current.copy(saving = true)
            viewModelScope.launch {
                val result = runCatching { ratingRepository.save(Rating(date, face, current.feelings)) }
                draft.update { it?.copy(saving = false) }
                result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
                effects.send(if (result.isSuccess) RatingEffect.Saved else RatingEffect.SaveFailed)
            }
        }

        private data class Draft(
            val feelings: Set<String>,
            val face: Int?,
            val saving: Boolean = false,
        ) {
            val canSave: Boolean
                get() = face != null && !saving && RatingFeelingRows.any { row -> row.any { it in feelings } }
        }

        private companion object {
            const val WEEK_DAYS = 7
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
