package pl.thelpy.core.datastore

import kotlinx.serialization.Serializable
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/*
 * On-disk JSON documents (before encryption). Kept separate from the public types so their shape can evolve
 * independently; fields only get added with defaults (old files must still decode). Times are stored as
 * numbers (epoch millis, minute of day, epoch day) and mapped totally (out-of-range values are clamped), so a
 * readable but odd document never throws while mapping.
 */

@Serializable
internal data class SessionDocument(
    val session: SessionJson? = null,
)

@Serializable
internal data class SessionJson(
    val patientId: String,
    val alias: String,
    val accessToken: String,
    val refreshToken: String,
    val accessTokenExpiresAtMillis: Long,
)

@Serializable
internal data class SettingsDocument(
    val ratingReminderEnabled: Boolean? = null,
    val ratingReminderMinuteOfDay: Int? = null,
    val momentPromptLimit: Int? = null,
    val quietHoursStartMinuteOfDay: Int? = null,
    val quietHoursEndMinuteOfDay: Int? = null,
    val onlyRecordMode: Boolean? = null,
    val consentNotifications: Boolean? = null,
    val consentSensorData: Boolean? = null,
    val consentMomentCounters: Boolean? = null,
    val appLockEnabled: Boolean? = null,
    val onboardingCompleted: Boolean? = null,
    val learningStartEpochDay: Long? = null,
    val sessionDaySheetShownFor: String? = null,
)

internal fun SessionJson.toStoredSession(): StoredSession =
    StoredSession(
        patientId = patientId,
        alias = alias,
        tokens = AuthTokens(accessToken, refreshToken, Instant.ofEpochMilli(accessTokenExpiresAtMillis)),
    )

internal fun StoredSession.toJson(): SessionJson =
    SessionJson(
        patientId = patientId,
        alias = alias,
        accessToken = tokens.accessToken,
        refreshToken = tokens.refreshToken,
        accessTokenExpiresAtMillis = tokens.accessTokenExpiresAt.toEpochMilli(),
    )

internal fun SettingsDocument.toAppSettings(): AppSettings {
    val defaults = AppSettings()
    return AppSettings(
        ratingReminderEnabled = ratingReminderEnabled ?: defaults.ratingReminderEnabled,
        ratingReminderTime = ratingReminderMinuteOfDay?.toLocalTime() ?: defaults.ratingReminderTime,
        momentPromptLimit =
            momentPromptLimit?.coerceIn(AppSettings.PROMPT_LIMIT_RANGE.first, AppSettings.PROMPT_LIMIT_RANGE.last),
        quietHoursStart = quietHoursStartMinuteOfDay?.toLocalTime(),
        quietHoursEnd = quietHoursEndMinuteOfDay?.toLocalTime(),
        onlyRecordMode = onlyRecordMode ?: defaults.onlyRecordMode,
        consents =
            Consents(
                notifications = consentNotifications ?: defaults.consents.notifications,
                sensorData = consentSensorData ?: defaults.consents.sensorData,
                momentCounters = consentMomentCounters ?: defaults.consents.momentCounters,
            ),
        appLockEnabled = appLockEnabled ?: defaults.appLockEnabled,
        onboardingCompleted = onboardingCompleted ?: defaults.onboardingCompleted,
        learningStartDate = learningStartEpochDay?.let(::epochDayToDate),
        sessionDaySheetShownFor = sessionDaySheetShownFor,
    )
}

internal fun AppSettings.toDocument(): SettingsDocument =
    SettingsDocument(
        ratingReminderEnabled = ratingReminderEnabled,
        ratingReminderMinuteOfDay = ratingReminderTime.minuteOfDay(),
        momentPromptLimit = momentPromptLimit,
        quietHoursStartMinuteOfDay = quietHoursStart?.minuteOfDay(),
        quietHoursEndMinuteOfDay = quietHoursEnd?.minuteOfDay(),
        onlyRecordMode = onlyRecordMode,
        consentNotifications = consents.notifications,
        consentSensorData = consents.sensorData,
        consentMomentCounters = consents.momentCounters,
        appLockEnabled = appLockEnabled,
        onboardingCompleted = onboardingCompleted,
        learningStartEpochDay = learningStartDate?.toEpochDay(),
        sessionDaySheetShownFor = sessionDaySheetShownFor,
    )

private const val MINUTES_PER_HOUR = 60
private const val LAST_MINUTE_OF_DAY = 24 * MINUTES_PER_HOUR - 1

private fun LocalTime.minuteOfDay(): Int = hour * MINUTES_PER_HOUR + minute

private fun Int.toLocalTime(): LocalTime {
    val minute = coerceIn(0, LAST_MINUTE_OF_DAY)
    return LocalTime.of(minute / MINUTES_PER_HOUR, minute % MINUTES_PER_HOUR)
}

private fun epochDayToDate(epochDay: Long): LocalDate =
    LocalDate.ofEpochDay(epochDay.coerceIn(LocalDate.MIN.toEpochDay(), LocalDate.MAX.toEpochDay()))
