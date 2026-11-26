package pl.thelpy.core.data.notifications

import pl.thelpy.core.common.TaskDayStatus
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.statusOn
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.MomentPromptSettings
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.TaskCompletion
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Instant
import java.time.LocalDate

/** A reminder at [at]: the daily rating or one homework task. */
internal sealed interface PlannedReminder {
    val at: Instant

    data class Rating(
        override val at: Instant,
    ) : PlannedReminder

    data class Task(
        override val at: Instant,
        val taskId: String,
        val title: String,
    ) : PlannedReminder

    /** Arousal field test: a random survey prompt, row [id] (`random-<date>-<index>`). */
    data class RandomSurvey(
        override val at: Instant,
        val id: String,
    ) : PlannedReminder
}

/** Everything the plan depends on (all local; nothing is sent anywhere). */
internal data class ReminderInputs(
    val settings: AppSettings,
    val config: PatientConfig?,
    val tasks: List<HomeworkTask>,
    val completions: List<TaskCompletion>,
    /** Arousal field test on: random survey prompts are planned. */
    val arousalTestEnabled: Boolean = false,
    /** Warsaw date of the phone app's first install: day 0 of the random survey plan; `null` = unknown. */
    val installDate: LocalDate? = null,
)

/**
 * Reminders on [dates] (Europe/Warsaw), sorted by time. Nothing without the notifications consent (P07/P29), without
 * a config or after the therapy has ended (P32: reminders off). The rating reminder needs the WELLBEING_RATING widget
 * and the setting (default 20:00); a task reminder needs HOMEWORK, the task's reminder time and the task being due
 * and not done that day ([statusOn]; an overdue one-off task is not reminded about).
 */
internal fun planReminders(
    inputs: ReminderInputs,
    dates: List<LocalDate>,
): List<PlannedReminder> {
    val config = inputs.config
    if (config == null || config.therapyStatus == TherapyStatus.ENDED || !inputs.settings.consents.notifications) {
        return emptyList()
    }
    return dates
        .flatMap { date ->
            val rating =
                if (WidgetType.WELLBEING_RATING in config.widgets && inputs.settings.ratingReminderEnabled) {
                    listOf(
                        PlannedReminder.Rating(
                            date.atTime(inputs.settings.ratingReminderTime).atZone(WARSAW_ZONE).toInstant(),
                        ),
                    )
                } else {
                    emptyList()
                }
            val tasks =
                if (WidgetType.HOMEWORK in config.widgets) {
                    inputs.tasks.mapNotNull { task ->
                        val time = task.reminderTime
                        if (time == null || task.statusOn(date, inputs.completions) != TaskDayStatus.DUE) {
                            null
                        } else {
                            PlannedReminder.Task(date.atTime(time).atZone(WARSAW_ZONE).toInstant(), task.id, task.title)
                        }
                    }
                } else {
                    emptyList()
                }
            rating + tasks + randomSurveys(inputs, config, date)
        }.sortedBy { it.at }
}

/** Arousal field test: the random prompts of [date] (see [RandomSurveyPlanner]); none when the test is off. */
private fun randomSurveys(
    inputs: ReminderInputs,
    config: PatientConfig,
    date: LocalDate,
): List<PlannedReminder> {
    val installDate = inputs.installDate
    if (!inputs.arousalTestEnabled || installDate == null) return emptyList()
    val quiet = MomentPromptSettings.resolve(inputs.settings, config.momentDefaults)
    return RandomSurveyPlanner
        .plan(date, installDate, quiet, RandomSurveyPlanner.SEED)
        .map { PlannedReminder.RandomSurvey(it.at, it.id) }
}
