package pl.thelpy.core.testing.fakes.repository

import pl.thelpy.core.model.Helpline
import pl.thelpy.core.model.HomeworkTask
import pl.thelpy.core.model.MomentDefaults
import pl.thelpy.core.model.NoteSectionDef
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.Session
import pl.thelpy.core.model.TaskKind
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * Persona P-27 domain data for tests (SPEC §9.2), matching the default mock fixtures. Times are fixed around the
 * `TestClock` default (Monday 2026-03-02 09:00 Europe/Warsaw): previous session Thursday 2026-02-26 17:00, next
 * Thursday 2026-03-05 17:00.
 */
public object TestData {
    public val previousSession: Session =
        Session("2b7e4f1a-8c3d-4e5f-a6b7-c8d9e0f1a2b3", Instant.parse("2026-02-26T16:00:00Z"), durationMinutes = 50)
    public val nextSession: Session =
        Session("9c4a1b2d-3e5f-4a6b-8c7d-e9f0a1b2c3d4", Instant.parse("2026-03-05T16:00:00Z"), durationMinutes = 50)

    public val noteSections: List<NoteSectionDef> =
        listOf(
            NoteSectionDef("week", "Co się wydarzyło w tym tygodniu", custom = false, order = 1),
            NoteSectionDef("feelings", "Jakie uczucia były obecne", custom = false, order = 2),
            NoteSectionDef("talk", "O czym chcę porozmawiać", custom = false, order = 3),
            NoteSectionDef("breathing", "Jak poszło ćwiczenie oddechu", custom = true, order = 4),
        )

    public val helplines: List<Helpline> =
        listOf(
            Helpline("h-112", "Numer alarmowy", "112", "Gdy zagrożone jest zdrowie lub życie", null, null, true, 1),
            Helpline(
                "h-116123",
                "Kryzysowy Telefon Zaufania dla dorosłych",
                "116 123",
                "Bezpłatny i anonimowy",
                "116sos.pl",
                "https://116sos.pl",
                false,
                2,
            ),
        )

    public val config: PatientConfig =
        PatientConfig(
            version = 3,
            alias = "P-27",
            therapistName = "Marta Wiśniewska",
            therapyStatus = TherapyStatus.ACTIVE,
            widgets =
                linkedSetOf(
                    WidgetType.MOMENTS,
                    WidgetType.WELLBEING_RATING,
                    WidgetType.HOMEWORK,
                    WidgetType.NOTES,
                ),
            sessions = listOf(previousSession, nextSession),
            noteSections = noteSections,
            helplines = helplines,
            learningPeriodDays = 7,
            momentDefaults = MomentDefaults(3, LocalTime.of(22, 0), LocalTime.of(7, 0)),
        )

    public val tasks: List<HomeworkTask> =
        listOf(
            HomeworkTask(
                id = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01",
                title = "Oddech 4-7-8",
                description = "Wieczorem, przed snem, 3 rundy.",
                kind = TaskKind.RECURRING,
                daysOfWeek = DayOfWeek.entries.toSet(),
                dueDate = null,
                reminderTime = LocalTime.of(21, 0),
                active = true,
            ),
            HomeworkTask(
                id = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e02",
                title = "Zapisz jedną sytuację, w której udało się powiedzieć „nie”",
                description = "Wystarczy kilka zdań.",
                kind = TaskKind.ONCE,
                daysOfWeek = emptySet(),
                dueDate = LocalDate.of(2026, 3, 5),
                reminderTime = null,
                active = true,
            ),
        )
}
