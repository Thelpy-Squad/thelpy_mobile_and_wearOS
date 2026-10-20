package pl.thelpy.core.data.sensing

import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.MomentDao
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.LearningPeriod
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentCandidate
import pl.thelpy.core.model.MomentPromptSettings
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.PatientConfig
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.notifications.ThelpyNotifier
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/** What happened to one detected episode. */
internal sealed interface DetectionOutcome {
    /** Stored and the patient was asked (P15 notification). */
    data class Prompted(
        val moment: Moment,
    ) : DetectionOutcome

    /** Stored "Do opisu" without a notification. */
    data class Silent(
        val moment: Moment,
        val reason: SilentReason,
    ) : DetectionOutcome

    /** Not stored: another moment started less than [DetectionOrchestrator.COOLDOWN] away. */
    data class SkippedCooldown(
        val candidate: MomentCandidate,
    ) : DetectionOutcome
}

/** Why a moment was saved silently, in the order the rules are checked. */
internal enum class SilentReason {
    /** The MOMENTS widget is off or the therapy has ended. */
    MOMENTS_UNAVAILABLE,

    /** "Tylko zapisuj, nie pytaj". */
    ONLY_RECORD,

    /** The day already has `dailyPromptLimit` automatic moments. */
    DAILY_LIMIT,

    /** Now is within the quiet hours. */
    QUIET_HOURS,

    /** The episode is older than [DetectionOrchestrator.MAX_PROMPT_AGE] (e.g. the watch synced a backlog). */
    STALE,

    /** No notification consent, no permission, or notifications blocked. */
    NOTIFICATIONS_OFF,
}

/**
 * Detection and rate limiting (SPEC §10.3 step 5, T-063), run by `DetectionWorker` after a sensor batch is stored:
 *
 * - **no sensor-data consent** (P07/P29) or **learning period** (not completed) → no automatic moments at all;
 * - **cooldown**: an episode starting less than [COOLDOWN] from another moment (watch or manual) is not stored;
 * - **daily limit**: the first `dailyPromptLimit` automatic moments of a day (Europe/Warsaw, by start) may ask; later
 *   ones are stored silently;
 * - **quiet hours** (now, wall clock) and **"only record"** → stored silently;
 * - an episode older than [MAX_PROMPT_AGE] is stored silently ("przed chwilą" would not be true);
 * - without the notification consent / permission, or when moments are unavailable (widget off, therapy ended) →
 *   stored silently.
 *
 * Silent moments wait in P17 "Do opisu". Watch marks become MANUAL moments in `SensorRepository.mark` and never prompt.
 * Everything here is local; only bucket counts leave the phone (through `MomentRepository`).
 */
@Suppress("LongParameterList") // Each input of the rules, the notifier and the clock.
internal class DetectionOrchestrator
    @Inject
    constructor(
        database: ThelpyDatabase,
        private val detection: MomentDetection,
        private val learningPeriodRepository: LearningPeriodRepository,
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        private val notifier: ThelpyNotifier,
        private val clock: Clock,
    ) {
        private val momentDao: MomentDao = database.momentDao()

        /** Detects over windows starting before [until]; returns what happened to each new episode, oldest first. */
        suspend fun run(until: Instant): List<DetectionOutcome> {
            val settings = settingsRepository.settings.first()
            // A detection queued before the sensor-data consent was withdrawn finds nothing (T-072).
            val active =
                settings.consents.sensorData && learningPeriodRepository.current() is LearningPeriod.Completed
            val candidates = if (active) detection.newCandidates(until) else emptyList()
            if (candidates.isEmpty()) return emptyList()
            val config = configRepository.config.first()
            val prompt = MomentPromptSettings.resolve(settings, config?.momentDefaults)
            return candidates.map { candidate -> handle(candidate, settings, config, prompt) }
        }

        private suspend fun handle(
            candidate: MomentCandidate,
            settings: AppSettings,
            config: PatientConfig?,
            prompt: MomentPromptSettings,
        ): DetectionOutcome {
            val start = candidate.startedAt
            // Instants are stored as epoch millis: (start − 30 min, start + 30 min), both ends exclusive.
            val nearby =
                MomentSource.entries.sumOf { source ->
                    momentDao.countBetween(source, start.minus(COOLDOWN).plusMillis(1), start.plus(COOLDOWN))
                }
            if (nearby > 0) return DetectionOutcome.SkippedCooldown(candidate)
            // Counted before this moment is stored: the first `limit` moments of the day may ask.
            val sameDay = automaticMomentsOn(start)
            val moment = detection.record(candidate)
            val reason = silentReason(moment, sameDay, settings, config, prompt)
            return if (reason == null) {
                notifier.showMomentPrompt(moment.id)
                DetectionOutcome.Prompted(moment)
            } else {
                DetectionOutcome.Silent(moment, reason)
            }
        }

        private fun silentReason(
            moment: Moment,
            sameDayBefore: Int,
            settings: AppSettings,
            config: PatientConfig?,
            prompt: MomentPromptSettings,
        ): SilentReason? {
            val now = clock.instant()
            val unavailable =
                config != null && (config.therapyStatus == TherapyStatus.ENDED || WidgetType.MOMENTS !in config.widgets)
            return when {
                unavailable -> SilentReason.MOMENTS_UNAVAILABLE
                prompt.onlyRecord -> SilentReason.ONLY_RECORD
                sameDayBefore >= prompt.dailyPromptLimit -> SilentReason.DAILY_LIMIT
                prompt.isQuiet(now.atZone(WARSAW_ZONE).toLocalTime()) -> SilentReason.QUIET_HOURS
                Duration.between(moment.startedAt, now) > MAX_PROMPT_AGE -> SilentReason.STALE
                !settings.consents.notifications || !notifier.canPost() -> SilentReason.NOTIFICATIONS_OFF
                else -> null
            }
        }

        private suspend fun automaticMomentsOn(start: Instant): Int {
            val day = start.warsawDate()
            val from = day.atStartOfDay(WARSAW_ZONE).toInstant()
            val to = day.plusDays(1).atStartOfDay(WARSAW_ZONE).toInstant()
            return momentDao.countBetween(MomentSource.WATCH, from, to)
        }

        companion object {
            /** SPEC §10.3: no second moment within 30 min of another one. */
            val COOLDOWN: Duration = Duration.ofMinutes(30)

            /** A prompt says "przed chwilą": older episodes (late watch sync) are stored silently. */
            val MAX_PROMPT_AGE: Duration = Duration.ofMinutes(60)
        }
    }
