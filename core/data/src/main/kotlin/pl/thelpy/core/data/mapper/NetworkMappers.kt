package pl.thelpy.core.data.mapper

import pl.thelpy.core.database.model.TaskEntity
import pl.thelpy.core.model.ConfiguredEmotion
import pl.thelpy.core.model.EmotionValence
import pl.thelpy.core.model.Helpline
import pl.thelpy.core.model.MomentDefaults
import pl.thelpy.core.model.NoteSectionDef
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TaskKind
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeParseException
import pl.thelpy.core.network.generated.model.DayOfWeek as DayOfWeekDto
import pl.thelpy.core.network.generated.model.EmotionValence as EmotionValenceDto
import pl.thelpy.core.network.generated.model.GeneralConfig as GeneralConfigDto
import pl.thelpy.core.network.generated.model.Helpline as HelplineDto
import pl.thelpy.core.network.generated.model.NoteSection as NoteSectionDto
import pl.thelpy.core.network.generated.model.PatientEmotion as PatientEmotionDto
import pl.thelpy.core.network.generated.model.SessionStatus as SessionStatusDto
import pl.thelpy.core.network.generated.model.TaskDefinition as TaskDto
import pl.thelpy.core.network.generated.model.TaskKind as TaskKindDto
import pl.thelpy.core.network.generated.model.TherapyStatus as TherapyStatusDto
import pl.thelpy.core.network.generated.model.UpcomingSession as UpcomingSessionDto

/*
 * Contract DTOs → domain models / Room entities. Mapping is total and tolerant (SPEC §8): unknown enum values,
 * missing optional fields and malformed times never throw.
 */

/** SPEC P19 defaults, used when the server sends no or an unreadable quiet-hours time. */
internal val DEFAULT_QUIET_HOURS_START: LocalTime = LocalTime.of(22, 0)
internal val DEFAULT_QUIET_HOURS_END: LocalTime = LocalTime.of(7, 0)

/** SPEC P19 default prompt limit and SPEC §10.3 learning period, used when the server leaves them out. */
internal const val DEFAULT_DAILY_PROMPT_LIMIT: Int = 3
internal const val DEFAULT_LEARNING_PERIOD_DAYS: Int = 7

/**
 * The responses that make up the patient configuration since backend API 1.1.0 (D-096): `GET /patient/config`,
 * `/patient/config/notes`, `/patient/config/emotions`, `/patient/sessions/upcoming` and `/helplines`.
 */
internal data class ConfigBundle(
    val general: GeneralConfigDto,
    val noteSections: List<NoteSectionDto>,
    val emotions: List<PatientEmotionDto>,
    val sessions: List<UpcomingSessionDto>,
    val helplines: List<HelplineDto>,
)

internal fun ConfigBundle.toModel(): PatientConfig =
    PatientConfig(
        version = general.version,
        alias = general.alias.orEmpty(),
        therapistName = general.therapistDisplayName.orEmpty(),
        // Only an explicit ENDED switches to the "therapy ended" mode; PENDING and unknown values keep the app usable.
        therapyStatus =
            if (general.therapyStatus ==
                TherapyStatusDto.ENDED
            ) {
                TherapyStatus.ENDED
            } else {
                TherapyStatus.ACTIVE
            },
        widgets = general.enabledWidgets(),
        sessions =
            sessions
                .filter { it.status != SessionStatusDto.CANCELLED }
                .map { Session(id = it.id.toString(), startsAt = it.scheduledAt.toInstant(), it.durationMinutes) }
                .distinctBy { it.id }
                .sortedBy { it.startsAt },
        noteSections =
            noteSections
                .mapIndexed { index, section ->
                    NoteSectionDef(
                        key = section.key,
                        title = section.title,
                        custom = section.custom ?: false,
                        order = section.sortOrder ?: index,
                    )
                }.sortedBy { it.order },
        helplines = helplines.mapIndexed { index, helpline -> helpline.toHelpline(index) }.sortedBy { it.order },
        learningPeriodDays = (general.learningPeriodDays ?: DEFAULT_LEARNING_PERIOD_DAYS).coerceAtLeast(0),
        momentDefaults = general.toMomentDefaults(),
        emotions = emotions.mapIndexedNotNull { index, emotion -> emotion.toModelOrNull(index) }.sortedBy { it.order },
    )

/** Widget flags in the fixed order of the Dziś screen; a missing flag counts as disabled. */
private fun GeneralConfigDto.enabledWidgets(): Set<WidgetType> =
    buildSet {
        if (widgetMoments == true) add(WidgetType.MOMENTS)
        if (widgetWellbeingRating == true) add(WidgetType.WELLBEING_RATING)
        if (widgetTasks == true) add(WidgetType.HOMEWORK)
        if (widgetNotes == true) add(WidgetType.NOTES)
    }

private fun HelplineDto.toHelpline(index: Int): Helpline =
    Helpline(
        id = id.toString(),
        name = name,
        number = number,
        availability = availability,
        chatLabel = chatLabel,
        chatUrl = chatUrl,
        emphasized = emphasized ?: false,
        order = sortOrder ?: index,
    )

/** An emotion with an unknown valence cannot be placed in a section, so it is dropped (`null`). */
private fun PatientEmotionDto.toModelOrNull(index: Int): ConfiguredEmotion? {
    val valence =
        when (valence) {
            EmotionValenceDto.POSITIVE -> EmotionValence.POSITIVE
            EmotionValenceDto.NEGATIVE -> EmotionValence.NEGATIVE
            EmotionValenceDto.unknown_default_open_api -> return null
        }
    return ConfiguredEmotion(key = key, label = label, valence = valence, order = sortOrder ?: index)
}

private fun GeneralConfigDto.toMomentDefaults(): MomentDefaults =
    MomentDefaults(
        dailyPromptLimit =
            (dailyPromptLimit ?: DEFAULT_DAILY_PROMPT_LIMIT).coerceIn(
                PROMPT_LIMIT_MIN,
                PROMPT_LIMIT_MAX,
            ),
        quietHoursStart = parseTimeOrNull(quietHoursStart) ?: DEFAULT_QUIET_HOURS_START,
        quietHoursEnd = parseTimeOrNull(quietHoursEnd) ?: DEFAULT_QUIET_HOURS_END,
    )

private const val PROMPT_LIMIT_MIN = 0
private const val PROMPT_LIMIT_MAX = 5

/** `HH:mm` → [LocalTime]; `null` for anything unreadable. */
internal fun parseTimeOrNull(value: String?): LocalTime? =
    value?.let {
        try {
            LocalTime.parse(it)
        } catch (_: DateTimeParseException) {
            null
        }
    }

/** A task whose kind this client does not know cannot be scheduled, so it is dropped (`null`). */
internal fun TaskDto.toEntityOrNull(): TaskEntity? {
    val kind =
        when (kind) {
            TaskKindDto.ONCE -> TaskKind.ONCE
            TaskKindDto.RECURRING -> TaskKind.RECURRING
            TaskKindDto.unknown_default_open_api -> return null
        }
    return TaskEntity(
        id = id.toString(),
        title = title,
        description = description.orEmpty(),
        kind = kind,
        daysOfWeek = daysOfWeek.orEmpty().mapNotNullTo(sortedSetOf()) { it.toJavaDay() },
        dueDate = dueDate,
        reminderTime = parseTimeOrNull(reminderTime),
        // The endpoint returns active tasks only; a missing flag means active.
        active = active ?: true,
    )
}

private fun DayOfWeekDto.toJavaDay(): DayOfWeek? =
    when (this) {
        DayOfWeekDto.MON -> DayOfWeek.MONDAY
        DayOfWeekDto.TUE -> DayOfWeek.TUESDAY
        DayOfWeekDto.WED -> DayOfWeek.WEDNESDAY
        DayOfWeekDto.THU -> DayOfWeek.THURSDAY
        DayOfWeekDto.FRI -> DayOfWeek.FRIDAY
        DayOfWeekDto.SAT -> DayOfWeek.SATURDAY
        DayOfWeekDto.SUN -> DayOfWeek.SUNDAY
        DayOfWeekDto.unknown_default_open_api -> null
    }
