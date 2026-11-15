package pl.thelpy.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.common.TaskDayStatus
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.nowInWarsaw
import pl.thelpy.core.common.statusOn
import pl.thelpy.core.common.today
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.MomentRepository
import pl.thelpy.core.data.repository.NotesRepository
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.Note
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.Rating
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/**
 * P10 Dziś. Everything is derived from the cached config ([ConfigRepository.config]) and local data; without a
 * cached config the view model asks for one refresh and shows [TodayUiState.Error] (with retry) if it fails.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("LongParameterList") // One repository per widget plus config, settings and the clock.
internal class TodayViewModel
    @Inject
    constructor(
        private val configRepository: ConfigRepository,
        private val ratingRepository: RatingRepository,
        private val momentRepository: MomentRepository,
        private val taskRepository: TaskRepository,
        private val notesRepository: NotesRepository,
        private val settingsRepository: SettingsRepository,
        private val clock: Clock,
    ) : ViewModel() {
        private val sessionCalendar = SessionCalendar(clock)
        private val loadFailed = MutableStateFlow(false)
        private val effectChannel = Channel<TodayEffect>(Channel.BUFFERED)

        val effects: Flow<TodayEffect> = effectChannel.receiveAsFlow()

        val uiState: StateFlow<TodayUiState> =
            configRepository.config
                .flatMapLatest { config ->
                    if (config == null) {
                        loadFailed.map { failed -> if (failed) TodayUiState.Error else TodayUiState.Loading }
                    } else {
                        content(config)
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TodayUiState.Loading)

        init {
            viewModelScope.launch {
                if (configRepository.config.first() == null) refreshConfig()
            }
        }

        fun onEvent(event: TodayEvent) {
            when (event) {
                TodayEvent.MarkMoment -> markMoment()

                TodayEvent.Retry -> viewModelScope.launch { refreshConfig() }

                // Navigation is handled by the route.
                TodayEvent.OpenHelp, TodayEvent.OpenProfile, TodayEvent.OpenRating, TodayEvent.OpenMoments,
                TodayEvent.OpenTherapy, TodayEvent.OpenNotes, TodayEvent.OpenCalendar,
                -> Unit
            }
        }

        private suspend fun refreshConfig() {
            loadFailed.value = false
            configRepository.refresh().onFailure { loadFailed.value = true }
        }

        private fun markMoment() {
            viewModelScope.launch {
                val effect =
                    runCatching { momentRepository.markNow() }
                        .onFailure { if (it is CancellationException) throw it }
                        .fold(
                            onSuccess = { moment ->
                                TodayEffect.MomentMarked(
                                    momentId = moment.id,
                                    time =
                                        moment.startedAt
                                            .atZone(WARSAW_ZONE)
                                            .toLocalTime()
                                            .truncatedTo(ChronoUnit.MINUTES),
                                )
                            },
                            onFailure = { TodayEffect.MarkMomentFailed },
                        )
                effectChannel.send(effect)
            }
        }

        private fun content(config: PatientConfig): Flow<TodayUiState> {
            val today = clock.today()
            val monday = today.with(DayOfWeek.MONDAY)
            val tasks =
                combine(
                    taskRepository.tasks,
                    taskRepository.observeCompletions(today.minusDays(ONCE_TASK_LOOKBACK_DAYS), today),
                ) { tasks, completions -> todayTaskProgress(tasks, completions, today) }
            return combine(
                ratingRepository.observeRatings(monday, monday.plusDays(DAYS_PER_WEEK - 1)),
                momentRepository.observeMoments(MomentStatus.TO_DESCRIBE).map { it.size },
                tasks,
                notesRepository.activeNote,
                settingsRepository.settings,
            ) { weekRatings, toDescribe, taskProgress, note, settings ->
                buildContent(
                    TodayInputs(config, weekRatings, toDescribe, taskProgress, note, settings),
                )
            }
        }

        private fun buildContent(inputs: TodayInputs): TodayUiState.Content {
            val config = inputs.config
            val today = clock.today()
            val ended = config.therapyStatus == TherapyStatus.ENDED
            val learning = !ended && WidgetType.MOMENTS in config.widgets && isLearning(inputs.settings, config, today)
            val rating = inputs.weekRatings.firstOrNull { it.date == today }
            val cards =
                CARD_ORDER.filter { it in config.widgets }.map { widget ->
                    when (widget) {
                        WidgetType.WELLBEING_RATING -> TodayCard.Rating(face = rating?.face)
                        WidgetType.MOMENTS -> TodayCard.Moments(toDescribe = inputs.toDescribe, learning = learning)
                        WidgetType.HOMEWORK -> inputs.tasks
                        else -> TodayCard.Notes(snippet = noteSnippet(inputs.note, config))
                    }
                }
            return TodayUiState.Content(
                greeting = greeting(),
                session = if (ended) null else session(config, today),
                therapyEnded = ended,
                learning = learning,
                cards = cards,
                canMarkMoment = !ended && WidgetType.MOMENTS in config.widgets,
                week = if (WidgetType.WELLBEING_RATING in config.widgets) week(inputs, today) else emptyList(),
            )
        }

        /** Monday to Sunday of this week for the calendar card (D-097). */
        private fun week(
            inputs: TodayInputs,
            today: LocalDate,
        ): List<TodayWeekDay> {
            val faces = inputs.weekRatings.associate { it.date to it.face }
            val monday = today.with(DayOfWeek.MONDAY)
            return (0 until DAYS_PER_WEEK).map { offset ->
                val date = monday.plusDays(offset)
                TodayWeekDay(
                    date = date,
                    face = faces[date],
                    session = sessionCalendar.isSessionDay(inputs.config.sessions, date),
                )
            }
        }

        private fun greeting(): TodayGreeting {
            val hour = clock.nowInWarsaw().hour
            return if (hour in DAY_GREETING_HOURS) TodayGreeting.Day else TodayGreeting.Evening
        }

        private fun session(
            config: PatientConfig,
            today: LocalDate,
        ): TodaySession? {
            val todaySession = sessionCalendar.sessionOn(config.sessions, today)
            val session = todaySession ?: sessionCalendar.nextSession(config.sessions) ?: return null
            val start = session.startsAt.atZone(WARSAW_ZONE)
            val date = session.startsAt.warsawDate()
            return TodaySession(
                date = date,
                time = start.toLocalTime(),
                daysUntil = ChronoUnit.DAYS.between(today, date),
                viewToday = todaySession != null,
                therapistName = config.therapistName,
            )
        }

        private fun isLearning(
            settings: AppSettings,
            config: PatientConfig,
            today: LocalDate,
        ): Boolean {
            val start = settings.learningStartDate ?: return false
            return today.isBefore(start.plusDays(config.learningPeriodDays.toLong()))
        }

        private fun noteSnippet(
            note: Note?,
            config: PatientConfig,
        ): String? {
            val order = config.noteSections.associate { it.key to it.order }
            return note
                ?.sections
                ?.sortedBy { order[it.key] ?: Int.MAX_VALUE }
                ?.map { it.text.trim().replace(WHITESPACE, " ") }
                ?.firstOrNull { it.isNotEmpty() }
                ?.take(SNIPPET_MAX_LENGTH)
        }

        private data class TodayInputs(
            val config: PatientConfig,
            /** Ratings of this week (Monday to Sunday), today's included. */
            val weekRatings: List<Rating>,
            val toDescribe: Int,
            val tasks: TodayCard.Tasks,
            val note: Note?,
            val settings: AppSettings,
        )

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
            const val SNIPPET_MAX_LENGTH = 160
            const val DAYS_PER_WEEK = 7L
            val DAY_GREETING_HOURS = 5..17
            val WHITESPACE = Regex("\\s+")
            val CARD_ORDER =
                listOf(WidgetType.WELLBEING_RATING, WidgetType.MOMENTS, WidgetType.HOMEWORK, WidgetType.NOTES)

            /** A one-off task done on an earlier day within this window no longer counts for today. */
            const val ONCE_TASK_LOOKBACK_DAYS = 60L
        }
    }

/**
 * Today's homework ([statusOn], shared with the Terapia tab and reminders): recurring tasks due on today's weekday plus
 * one-off tasks not completed on an earlier day (they can be done any day until they are done; an overdue one is
 * "Czeka", never an alarm). [TodayCard.Tasks.done] counts those with a completion dated today.
 */
internal fun todayTaskProgress(
    tasks: List<HomeworkTask>,
    completions: List<TaskCompletion>,
    today: LocalDate,
): TodayCard.Tasks {
    val statuses = tasks.filter { it.active }.map { it.statusOn(today, completions) }
    return TodayCard.Tasks(
        done = statuses.count { it == TaskDayStatus.DONE },
        total = statuses.count { it.countsForDay },
    )
}
