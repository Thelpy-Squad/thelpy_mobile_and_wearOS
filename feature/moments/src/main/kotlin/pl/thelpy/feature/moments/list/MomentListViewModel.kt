package pl.thelpy.feature.moments.list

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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.SensorRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.TherapyStatus
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * P17: the patient's moments (local only), filtered "Do opisu / Wszystkie" and grouped by day, plus the learning
 * banner while the watch has no baseline yet.
 */
@HiltViewModel
internal class MomentListViewModel
    @Inject
    constructor(
        momentRepository: MomentRepository,
        settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        sensorRepository: SensorRepository,
        private val clock: Clock,
    ) : ViewModel() {
        /** `null` = not chosen yet: "Do opisu" while something waits to be described, otherwise "Wszystkie". */
        private val selectedFilter = MutableStateFlow<MomentFilter?>(null)
        private val effects = Channel<MomentListEffect>(Channel.BUFFERED)
        val effect: Flow<MomentListEffect> = effects.receiveAsFlow()

        private val learning: Flow<LearningPeriod?> =
            combine(
                settingsRepository.settings.map { it.learningStartDate }.distinctUntilChanged(),
                configRepository.config.map { it?.learningPeriodDays }.distinctUntilChanged(),
                sensorRepository.latestBaseline.map { it != null }.distinctUntilChanged(),
            ) { startDate, periodDays, hasBaseline ->
                learningPeriod(startDate, periodDays ?: DEFAULT_LEARNING_DAYS, hasBaseline, clock.today())
            }

        val uiState: StateFlow<MomentListUiState> =
            combine(momentRepository.moments, selectedFilter, learning) { moments, selected, learning ->
                if (moments.isEmpty()) {
                    MomentListUiState.Empty(learning)
                } else {
                    val toDescribe = moments.count { it.status == MomentStatus.TO_DESCRIBE }
                    val filter = selected ?: if (toDescribe > 0) MomentFilter.TO_DESCRIBE else MomentFilter.ALL
                    val shown =
                        if (filter == MomentFilter.TO_DESCRIBE) {
                            moments.filter { it.status == MomentStatus.TO_DESCRIBE }
                        } else {
                            moments
                        }
                    MomentListUiState.Content(
                        filter = filter,
                        days = groupByDay(shown),
                        toDescribeCount = toDescribe,
                        learning = learning,
                        today = clock.today(),
                    )
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MomentListUiState.Loading)

        fun onEvent(event: MomentListEvent) {
            when (event) {
                is MomentListEvent.FilterSelected -> {
                    selectedFilter.value = event.filter
                }

                is MomentListEvent.MomentClicked -> {
                    openMoment(event.id)
                }
            }
        }

        /** A moment to describe opens P16, any other P18; after the therapy ended (P32) always the read-only P18. */
        private fun openMoment(id: String) {
            val content = uiState.value as? MomentListUiState.Content ?: return
            val item = content.days.firstNotNullOfOrNull { day -> day.moments.firstOrNull { it.id == id } } ?: return
            viewModelScope.launch {
                val ended = configRepository.config.first()?.therapyStatus == TherapyStatus.ENDED
                val describe = item.toDescribe && !ended
                effects.send(if (describe) MomentListEffect.OpenDescribe(id) else MomentListEffect.OpenDetail(id))
            }
        }

        internal companion object {
            /** SPEC §10.3 when the config is not cached yet. */
            const val DEFAULT_LEARNING_DAYS: Int = 7
            private const val STOP_TIMEOUT_MS = 5_000L

            /**
             * Learning while there is no baseline and the period (from [startDate], if sensor collection has started)
             * has not ended; after the period the banner disappears even if the baseline still waits for data.
             */
            fun learningPeriod(
                startDate: LocalDate?,
                periodDays: Int,
                hasBaseline: Boolean,
                today: LocalDate,
            ): LearningPeriod? {
                val periodOver = startDate != null && !today.isBefore(startDate.plusDays(periodDays.toLong()))
                return if (hasBaseline || periodDays <= 0 || periodOver) null else LearningPeriod(periodDays)
            }

            /** Newest day first, newest moment first within a day (Europe/Warsaw). */
            fun groupByDay(moments: List<Moment>): List<MomentDay> =
                moments
                    .sortedByDescending { it.startedAt }
                    .groupBy { it.startedAt.atZone(WARSAW_ZONE).toLocalDate() }
                    .map { (date, list) -> MomentDay(date, list.map { it.toItem() }) }

            private fun Moment.toItem(): MomentListItem =
                MomentListItem(
                    id = id,
                    time = startedAt.atZone(WARSAW_ZONE).toLocalTime(),
                    source = source,
                    toDescribe = status == MomentStatus.TO_DESCRIBE,
                    takeToSession = takeToSession,
                    description = description,
                    feelings = feelings,
                )
        }
    }
