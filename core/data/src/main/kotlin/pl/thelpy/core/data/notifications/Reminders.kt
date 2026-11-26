package pl.thelpy.core.data.notifications

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pl.thelpy.core.common.DefaultDispatcher
import pl.thelpy.core.common.TaskDayStatus
import pl.thelpy.core.common.statusOn
import pl.thelpy.core.common.today
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.LocalDataEraser
import pl.thelpy.core.data.repository.RatingRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.notifications.ReminderAlarm
import pl.thelpy.core.notifications.ReminderCoordinator
import pl.thelpy.core.notifications.TaskDoneHandler
import pl.thelpy.core.notifications.ThelpyNotifier
import java.time.Clock
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Daily rating and task reminders (SPEC §11). `ThelpyApplication` calls [start] once per process. */
public interface Reminders {
    /**
     * Keeps the alarm in line with local data: settings (time, on/off, consent), config refresh (widgets, therapy
     * status), task list and completions. Idempotent.
     */
    public fun start()
}

/**
 * Implements [Reminders] for the app and [ReminderCoordinator] for the receivers of `:core:notifications`. One inexact
 * alarm points at the next reminder of today or tomorrow ([planReminders]); when it fires, every reminder due since the
 * last alarm (at most [MAX_LATE] back) is shown — the rating one only if today has no rating yet. With the arousal test
 * on, the random survey prompts are reminders too, shown with their survey row ([ArousalTestRepository]).
 */
@Singleton
@Suppress("LongParameterList") // Every input of the plan, the two outputs (notifier, alarm), clock and dispatcher.
public class DefaultReminders
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        private val taskRepository: TaskRepository,
        private val ratingRepository: RatingRepository,
        private val arousalTest: ArousalTestRepository,
        private val installDates: InstallDateSource,
        private val notifier: ThelpyNotifier,
        private val alarm: ReminderAlarm,
        private val clock: Clock,
        @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : Reminders,
        ReminderCoordinator,
        LocalDataEraser {
        private val started = AtomicBoolean(false)
        private val scope by lazy { CoroutineScope(SupervisorJob() + defaultDispatcher) }

        override fun start() {
            if (started.getAndSet(true)) return
            notifier.ensureChannels()
            scope.launch { inputs().collectLatest(::schedule) }
        }

        override suspend fun reschedule() {
            schedule(inputs().first())
        }

        override suspend fun onAlarm() {
            val inputs = inputs().first()
            val now = clock.instant()
            val today = clock.today()
            val earliest = now.minus(MAX_LATE)
            val from = alarm.lastHandled?.takeIf { it.isAfter(earliest) } ?: earliest
            val due = planReminders(inputs, listOf(today)).filter { it.at.isAfter(from) && !it.at.isAfter(now) }
            // One survey notification has one id, so of two prompts due at once only the later one can be seen. The
            // earlier one is skipped: no row, as it was never shown.
            val latestSurvey = due.filterIsInstance<PlannedReminder.RandomSurvey>().maxByOrNull { it.at }
            due
                .filter { it !is PlannedReminder.RandomSurvey || it == latestSurvey }
                .forEach { reminder ->
                    when (reminder) {
                        is PlannedReminder.Rating -> {
                            if (ratingRepository.observeRating(today).first() == null) notifier.showRatingReminder()
                        }

                        is PlannedReminder.Task -> {
                            notifier.showTaskReminder(reminder.taskId, reminder.title)
                        }

                        is PlannedReminder.RandomSurvey -> {
                            notifier.showSurveyPrompt(arousalTest.onRandomPrompted(reminder.id, reminder.at))
                        }
                    }
                }
            alarm.markHandled(now)
            schedule(inputs)
        }

        override suspend fun erase() {
            alarm.clear()
            notifier.cancelAll()
        }

        private fun inputs(): Flow<ReminderInputs> {
            val today = clock.today()
            return combine(
                settingsRepository.settings,
                configRepository.config,
                taskRepository.tasks,
                taskRepository.observeCompletions(today.minusDays(COMPLETION_LOOKBACK_DAYS), today.plusDays(1)),
            ) { settings, config, tasks, completions ->
                val arousalTestEnabled = arousalTest.enabled
                ReminderInputs(
                    settings = settings,
                    config = config,
                    tasks = tasks,
                    completions = completions,
                    arousalTestEnabled = arousalTestEnabled,
                    installDate = if (arousalTestEnabled) installDates.firstInstallDate() else null,
                )
            }
        }

        private fun schedule(inputs: ReminderInputs) {
            val now = clock.instant()
            val today = clock.today()
            val next = planReminders(inputs, listOf(today, today.plusDays(1))).firstOrNull { it.at.isAfter(now) }
            if (next == null) alarm.cancel() else alarm.scheduleAt(next.at)
            // A task done in the app (or from another reminder) no longer needs its notification.
            inputs.tasks
                .filter { it.statusOn(today, inputs.completions) == TaskDayStatus.DONE }
                .forEach { notifier.cancelTaskReminder(it.id) }
            if (inputs.config?.therapyStatus == TherapyStatus.ENDED) notifier.cancelAll()
        }

        public companion object {
            /** An alarm delivered later than this (device off, Doze) does not show stale reminders. */
            public val MAX_LATE: Duration = Duration.ofHours(1)
            private const val COMPLETION_LOOKBACK_DAYS = 60L
        }
    }

/** The "Zrobione" action of a task reminder: today's completion through the outbox, at most once a day. */
public class CompletingTaskDoneHandler
    @Inject
    constructor(
        private val taskRepository: TaskRepository,
        private val configRepository: ConfigRepository,
        private val clock: Clock,
    ) : TaskDoneHandler {
        override suspend fun markDone(taskId: String) {
            val task = taskRepository.observeTask(taskId).first()
            val ended = configRepository.config.first()?.therapyStatus == TherapyStatus.ENDED
            if (task == null || !task.active || ended) return
            val today = clock.today()
            val status = task.statusOn(today, taskRepository.observeCompletionsForTask(taskId).first())
            if (status != TaskDayStatus.DONE && status != TaskDayStatus.DONE_EARLIER) {
                taskRepository.complete(taskId, today)
            }
        }
    }
