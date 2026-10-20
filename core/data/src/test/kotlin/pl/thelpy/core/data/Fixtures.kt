package pl.thelpy.core.data

/** Contract JSON for persona P-27 (SPEC §9.2) with fixed dates around the TestClock default (Mon 2026-03-02). */
internal object Fixtures {
    fun config(
        version: Int = 3,
        widgets: String = DEFAULT_WIDGETS,
        helplines: String = DEFAULT_HELPLINES,
        therapyStatus: String = "ACTIVE",
        quietHoursStart: String = "22:00",
    ): String =
        """
        {
          "version": $version,
          "alias": "P-27",
          "therapist": { "displayName": "Marta Wiśniewska" },
          "therapyStatus": "$therapyStatus",
          "widgets": $widgets,
          "sessions": [
            { "id": "9c4a1b2d-3e5f-4a6b-8c7d-e9f0a1b2c3d4", "startsAt": "2026-03-05T17:00:00+01:00",
              "durationMinutes": 50 },
            { "id": "2b7e4f1a-8c3d-4e5f-a6b7-c8d9e0f1a2b3", "startsAt": "2026-02-26T17:00:00+01:00",
              "durationMinutes": 50 }
          ],
          "noteSections": [
            { "key": "breathing", "title": "Jak poszło ćwiczenie oddechu", "custom": true, "order": 4 },
            { "key": "week", "title": "Co się wydarzyło w tym tygodniu", "custom": false, "order": 1 }
          ],
          "helplines": $helplines,
          "learningPeriodDays": 7,
          "momentDefaults": { "dailyPromptLimit": 3, "quietHoursStart": "$quietHoursStart", "quietHoursEnd": "07:00" }
        }
        """.trimIndent()

    const val DEFAULT_WIDGETS: String =
        """[
          { "type": "MOMENTS", "enabled": true },
          { "type": "WELLBEING_RATING", "enabled": true },
          { "type": "HOMEWORK", "enabled": true },
          { "type": "NOTES", "enabled": true },
          { "type": "INSIGHT", "enabled": false },
          { "type": "MEDITATION_V2", "enabled": true }
        ]"""

    const val DEFAULT_HELPLINES: String =
        """[
          { "id": "1a2b3c4d-0002-4000-8000-000000000002", "name": "Kryzysowy Telefon Zaufania dla dorosłych",
            "number": "116 123", "availability": "Bezpłatny i anonimowy", "chatLabel": "116sos.pl",
            "chatUrl": "https://116sos.pl", "emphasized": false, "order": 2 },
          { "id": "1a2b3c4d-0001-4000-8000-000000000001", "name": "Numer alarmowy", "number": "112",
            "availability": "Gdy zagrożone jest zdrowie lub życie", "chatLabel": null, "chatUrl": null,
            "emphasized": true, "order": 1 }
        ]"""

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
