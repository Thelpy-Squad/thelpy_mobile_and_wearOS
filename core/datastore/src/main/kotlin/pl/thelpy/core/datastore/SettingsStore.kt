package pl.thelpy.core.datastore

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalTime

/**
 * Patient's local settings (P07, P08, P19, P29). Encrypted on disk like the session.
 *
 * Moment settings are overrides: `null` means "use the therapist's `MomentDefaults` from the config"
 * (`dailyPromptLimit`, quiet hours; SPEC P19 defaults 3 and 22:00–07:00 come from there).
 */
public data class AppSettings(
    val ratingReminderEnabled: Boolean = true,
    val ratingReminderTime: LocalTime = DEFAULT_RATING_REMINDER_TIME,
    /** 0–5 prompts per day; `null` = config default. */
    val momentPromptLimit: Int? = null,
    val quietHoursStart: LocalTime? = null,
    val quietHoursEnd: LocalTime? = null,
    /** "Tylko zapisuj, nie pytaj": watch moments are saved silently. */
    val onlyRecordMode: Boolean = false,
    val consents: Consents = Consents(),
    /** App lock (T-071), default on (P08). */
    val appLockEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    /** First day of the learning period (baseline, SPEC §10.3); `null` until sensor data collection starts. */
    val learningStartDate: LocalDate? = null,
) {
    init {
        require(momentPromptLimit == null || momentPromptLimit in PROMPT_LIMIT_RANGE) {
            "momentPromptLimit must be in $PROMPT_LIMIT_RANGE, was $momentPromptLimit"
        }
    }

    public companion object {
        public val DEFAULT_RATING_REMINDER_TIME: LocalTime = LocalTime.of(20, 0)
        public val PROMPT_LIMIT_RANGE: IntRange = 0..5
    }
}

/** Consents from P07 / P29; all off until the patient turns them on. */
public data class Consents(
    val notifications: Boolean = false,
    /** "Dane z czujników" (processed on the phone only). */
    val sensorData: Boolean = false,
    /** "Liczniki momentów na serwerze" (date × part of day × source counts only). */
    val momentCounters: Boolean = false,
)

public interface SettingsStore {
    public val settings: Flow<AppSettings>

    /** Atomic read-modify-write. */
    public suspend fun update(transform: (AppSettings) -> AppSettings)

    /** Back to defaults (delete-all, unlink). */
    public suspend fun clear()
}
