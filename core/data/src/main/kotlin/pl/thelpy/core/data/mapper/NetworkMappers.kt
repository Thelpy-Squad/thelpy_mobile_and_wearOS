package pl.thelpy.core.data.mapper

import pl.thelpy.core.database.model.TaskEntity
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
import pl.thelpy.core.network.generated.model.Helpline as HelplineDto
import pl.thelpy.core.network.generated.model.MomentDefaults as MomentDefaultsDto
import pl.thelpy.core.network.generated.model.PatientConfig as PatientConfigDto
import pl.thelpy.core.network.generated.model.Task as TaskDto
import pl.thelpy.core.network.generated.model.TaskKind as TaskKindDto
import pl.thelpy.core.network.generated.model.TherapyStatus as TherapyStatusDto

/*
 * Contract DTOs → domain models / Room entities. Mapping is total and tolerant (SPEC §8): unknown enum values,
 * unknown widget types and malformed times never throw.
 */

/** SPEC P19 defaults, used when the server sends an unreadable quiet-hours time. */
internal val DEFAULT_QUIET_HOURS_START: LocalTime = LocalTime.of(22, 0)
internal val DEFAULT_QUIET_HOURS_END: LocalTime = LocalTime.of(7, 0)

internal fun PatientConfigDto.toModel(): PatientConfig =
    PatientConfig(
        version = version,
        alias = alias,
        therapistName = therapist.displayName,
        // An unknown status keeps the app usable: only an explicit ENDED switches to the "therapy ended" mode.
        therapyStatus = if (therapyStatus == TherapyStatusDto.ENDED) TherapyStatus.ENDED else TherapyStatus.ACTIVE,
        // Enabled, known widgets in server order; UNKNOWN (e.g. "MEDITATION_V2") is ignored.
        widgets =
            widgets
                .filter { it.enabled }
                .map { WidgetType.fromWire(it.type) }
                .filterTo(LinkedHashSet()) { it != WidgetType.UNKNOWN },
        sessions =
            sessions
                .map { Session(id = it.id.toString(), startsAt = it.startsAt.toInstant(), it.durationMinutes) }
                .sortedBy { it.startsAt },
        noteSections =
            noteSections
                .map { NoteSectionDef(key = it.key, title = it.title, custom = it.custom, order = it.order) }
                .sortedBy { it.order },
        helplines = helplines.map { it.toHelpline() }.sortedBy { it.order },
        learningPeriodDays = learningPeriodDays.coerceAtLeast(0),
        momentDefaults = momentDefaults.toMomentDefaults(),
    )

private fun HelplineDto.toHelpline(): Helpline =
    Helpline(
        id = id.toString(),
        name = name,
        number = number,
        availability = availability,
        chatLabel = chatLabel,
        chatUrl = chatUrl,
        emphasized = emphasized,
        order = order,
    )

private fun MomentDefaultsDto.toMomentDefaults(): MomentDefaults =
    MomentDefaults(
        dailyPromptLimit = dailyPromptLimit.coerceIn(PROMPT_LIMIT_MIN, PROMPT_LIMIT_MAX),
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
        description = description,
        kind = kind,
        daysOfWeek = daysOfWeek.orEmpty().mapNotNullTo(sortedSetOf()) { it.toJavaDay() },
        dueDate = dueDate,
        reminderTime = parseTimeOrNull(reminderTime),
        active = active,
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
