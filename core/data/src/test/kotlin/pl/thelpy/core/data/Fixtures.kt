package pl.thelpy.core.data

import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

/** Contract JSON for persona P-27 (SPEC §9.2) with fixed dates around the TestClock default (Mon 2026-03-02). */
internal object Fixtures {
    /** `GET /patient/config` (backend API 1.1.0 `GeneralConfig`, D-096). */
    fun config(
        version: Int = 3,
        widgets: Set<String> = DEFAULT_WIDGETS,
        therapyStatus: String = "ACTIVE",
        quietHoursStart: String = "22:00",
    ): String =
        """
        {
          "patientId": "$PATIENT_ID",
          "version": $version,
          "alias": "P-27",
          "therapyStatus": "$therapyStatus",
          "therapistDisplayName": "Marta Wiśniewska",
          "widgetMoments": ${"MOMENTS" in widgets},
          "widgetWellbeingRating": ${"WELLBEING_RATING" in widgets},
          "widgetTasks": ${"HOMEWORK" in widgets},
          "widgetNotes": ${"NOTES" in widgets},
          "learningPeriodDays": 7,
          "dailyPromptLimit": 3,
          "quietHoursStart": "$quietHoursStart",
          "quietHoursEnd": "07:00"
        }
        """.trimIndent()

    val DEFAULT_WIDGETS: Set<String> = setOf("MOMENTS", "WELLBEING_RATING", "HOMEWORK", "NOTES")

    /** `GET /patient/config/notes`, deliberately out of order. */
    const val NOTE_SECTIONS: String =
        """[
          { "key": "breathing", "title": "Jak poszło ćwiczenie oddechu", "custom": true, "sortOrder": 4 },
          { "key": "week", "title": "Co się wydarzyło w tym tygodniu", "custom": false, "sortOrder": 1 }
        ]"""

    /** `GET /patient/config/emotions`, one with a valence this client does not know. */
    const val EMOTIONS: String =
        """[
          { "key": "unease", "label": "Niepokój", "valence": "NEGATIVE", "sortOrder": 2 },
          { "key": "calm", "label": "Spokój", "valence": "POSITIVE", "sortOrder": 1 },
          { "key": "awe", "label": "Zachwyt", "valence": "MIXED_V2", "sortOrder": 3 }
        ]"""

    /** `GET /patient/sessions/upcoming`, out of order, with a cancelled one. */
    const val SESSIONS: String =
        """[
          { "id": "9c4a1b2d-3e5f-4a6b-8c7d-e9f0a1b2c3d4", "scheduledAt": "2026-03-05T17:00:00+01:00",
            "durationMinutes": 50, "status": "SCHEDULED" },
          { "id": "2b7e4f1a-8c3d-4e5f-a6b7-c8d9e0f1a2b3", "scheduledAt": "2026-02-26T17:00:00+01:00",
            "durationMinutes": 50, "status": "COMPLETED" },
          { "id": "4d5e6f7a-8b9c-4d0e-8f1a-2b3c4d5e6f7a", "scheduledAt": "2026-03-12T17:00:00+01:00",
            "durationMinutes": 50, "status": "CANCELLED" }
        ]"""

    /** `GET /helplines`, out of order. */
    const val DEFAULT_HELPLINES: String =
        """[
          { "id": "1a2b3c4d-0002-4000-8000-000000000002", "name": "Kryzysowy Telefon Zaufania dla dorosłych",
            "number": "116 123", "availability": "Bezpłatny i anonimowy", "chatLabel": "116sos.pl",
            "chatUrl": "https://116sos.pl", "emphasized": false, "sortOrder": 2 },
          { "id": "1a2b3c4d-0001-4000-8000-000000000001", "name": "Numer alarmowy", "number": "112",
            "availability": "Gdy zagrożone jest zdrowie lub życie", "chatLabel": null, "chatUrl": null,
            "emphasized": true, "sortOrder": 1 }
        ]"""

    /**
     * Answers the five configuration endpoints (D-096) with the given bodies; `null` for any other path, so a
     * test can combine it with its own routes.
     */
    fun configResponse(
        request: RecordedRequest,
        general: String = config(),
        noteSections: String = NOTE_SECTIONS,
        emotions: String = EMOTIONS,
        sessions: String = SESSIONS,
        helplines: String = DEFAULT_HELPLINES,
    ): MockResponse? =
        when (request.url.encodedPath) {
            "/patient/config" -> json(200, general)
            "/patient/config/notes" -> json(200, noteSections)
            "/patient/config/emotions" -> json(200, emotions)
            "/patient/sessions/upcoming" -> json(200, sessions)
            "/helplines" -> json(200, helplines)
            else -> null
        }

    /** The configuration endpoints only; every other path is `404`. */
    fun configServer(
        general: String = config(),
        noteSections: String = NOTE_SECTIONS,
        emotions: String = EMOTIONS,
        sessions: String = SESSIONS,
        helplines: String = DEFAULT_HELPLINES,
    ): (RecordedRequest) -> MockResponse =
        { request ->
            configResponse(request, general, noteSections, emotions, sessions, helplines) ?: problem(404, "NOT_FOUND")
        }

    const val TASK_BREATHING_ID: String = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e01"
    const val TASK_NO_ID: String = "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e02"

    const val TASKS: String =
        """
        { "tasks": [
          { "id": "$TASK_BREATHING_ID", "title": "Oddech 4-7-8", "description": "Wieczorem, przed snem, 3 rundy.",
            "kind": "RECURRING", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "dueDate": null,
            "reminderTime": "21:00", "active": true },
          { "id": "$TASK_NO_ID", "title": "Zapisz jedną sytuację", "description": "Wystarczy kilka zdań.",
            "kind": "ONCE", "daysOfWeek": null, "dueDate": "2026-03-05", "reminderTime": null, "active": true },
          { "id": "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e03", "title": "Spacer bez telefonu", "description": "",
            "kind": "RECURRING", "daysOfWeek": ["MON","WED","FRI","XYZ"], "reminderTime": "not-a-time",
            "active": false },
          { "id": "5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e04", "title": "Nowy rodzaj", "description": "",
            "kind": "WEEKLY_V2", "active": true }
        ] }
        """

    const val LINK_OK: String =
        """{"accessToken":"access-1","refreshToken":"refresh-1","expiresIn":900,
           "patientId":"7f3e2d1c-0b9a-4c8d-9e7f-6a5b4c3d2e1f","alias":"P-27"}"""

    const val PATIENT_ID: String = "7f3e2d1c-0b9a-4c8d-9e7f-6a5b4c3d2e1f"
}
