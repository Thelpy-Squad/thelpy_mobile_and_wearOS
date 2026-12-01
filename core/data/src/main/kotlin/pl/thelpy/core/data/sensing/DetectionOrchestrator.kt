package pl.thelpy.core.data.sensing

import kotlinx.coroutines.flow.first
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ArousalTestRepository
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
import pl.thelpy.core.model.WatchTiming
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.notifications.ThelpyNotifier
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/**
 * The on-watch model's entry into the moments (D-104): the phone's verdict ingest calls [onModelAlert] for the newest
 * alert that passed the model's filters (mute, persistence, rising edge, cooldown). The alert becomes a WATCH moment
 * under the same rules as before (30 min apart, daily prompt limit, quiet hours, "only record", widget and therapy
 * state, notification consent); no learning period. Local only.
 */
public interface ModelMoments {
    /**
     * Stores the model's alert at [alertAt] as a WATCH moment and asks the patient when the rules allow; returns
     * whether a moment was stored. [detectorVersion] names the model (`<id>@<version>`) on the moment.
     */
    public suspend fun onModelAlert(
        alertAt: Instant,
        detectorVersion: String,
    ): Boolean
}

/** Which detector turns sensor data into automatic moments (D-104); bound by `:app` per watch source. */
public enum class MomentDetector {
    /** The threshold detector over HRV windows (SPEC §10.3): the simulated watch of the mock flavor. */
    THRESHOLD,

    /** The on-watch arousal model ([ModelMoments]): every build with the real watch. */
    MODEL,
}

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

    /** The moment's day (Europe/Warsaw) already has `dailyPromptLimit` automatic moments. */
    DAILY_LIMIT,

    /** The moment started within the quiet hours. */
    QUIET_HOURS,

    /** The episode is older than [DetectionOrchestrator.MAX_PROMPT_AGE] (e.g. the watch synced a backlog). */
    STALE,

    /** No notification consent, no permission, or notifications blocked. */
    NOTIFICATIONS_OFF,
}

/**
 * Detection and rate limiting (SPEC §10.3 step 5, T-063), run by `DetectionWorker` after sensor batches are stored.
 * Episodes are handled in window order, and cooldown, daily limit and quiet hours are evaluated on the **moment's own
 * time** (its start), never on the processing time, so a backlog synced hours later is judged like live data (W-005):
 *
 * - **no sensor-data consent** (P07/P29) or **learning period** (not completed) → no automatic moments at all;
 * - **cooldown**: an episode starting less than [COOLDOWN] from another moment (watch or manual) is not stored;
 * - **daily limit**: the first `dailyPromptLimit` automatic moments of a day (Europe/Warsaw, the moment's day) may
 *   ask; later ones are stored silently;
 * - **quiet hours** (the moment's start, Warsaw wall clock) and **"only record"** → stored silently;
 * - an episode older than [MAX_PROMPT_AGE] when it is processed (a backlog after a disconnect) is stored silently
 *   ("przed chwilą" would not be true); this is the only rule that looks at the clock;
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
        private val arousalTest: ArousalTestRepository,
        private val clock: Clock,
    ) : ModelMoments {
        private val momentDao: MomentDao = database.momentDao()

        /**
         * Detects over windows starting before [until] (from [MomentDetection.LOOKBACK] before [changedFrom], the
         * oldest changed window); returns what happened to each new episode, oldest first.
         */
        suspend fun run(
            until: Instant,
            changedFrom: Instant = until,
        ): List<DetectionOutcome> {
            val settings = settingsRepository.settings.first()
            // A detection queued before the sensor-data consent was withdrawn finds nothing (T-072).
            val active =
                settings.consents.sensorData && learningPeriodRepository.current() is LearningPeriod.Completed
            val candidates = if (active) detection.newCandidates(until, changedFrom) else emptyList()
            if (candidates.isEmpty()) return emptyList()
            val config = configRepository.config.first()
            val prompt = MomentPromptSettings.resolve(settings, config?.momentDefaults)
            return candidates.map { candidate -> handle(candidate, settings, config, prompt) }
        }

        override suspend fun onModelAlert(
            alertAt: Instant,
            detectorVersion: String,
        ): Boolean {
            val settings = settingsRepository.settings.first()
            val candidate =
                MomentCandidate(
                    startedAt = alertAt,
                    endedAt = alertAt,
                    confidence = 1.0,
                    detectorVersion = "$MODEL_DETECTOR_PREFIX$detectorVersion",
                )
            // Verdicts are stored only with the sensor-data consent; a withdrawn consent stops the moments too.
            if (!settings.consents.sensorData ||
                momentDao.get(MomentDetection.momentId(candidate)) != null
            ) {
                return false
            }
            val config = configRepository.config.first()
            val prompt = MomentPromptSettings.resolve(settings, config?.momentDefaults)
            return handle(candidate, settings, config, prompt) !is DetectionOutcome.SkippedCooldown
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
                arousalTest.onAlertPrompted(moment.id, moment.startedAt)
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
            val start = moment.startedAt
            val unavailable =
                config != null && (config.therapyStatus == TherapyStatus.ENDED || WidgetType.MOMENTS !in config.widgets)
            return when {
                unavailable -> SilentReason.MOMENTS_UNAVAILABLE
                prompt.onlyRecord -> SilentReason.ONLY_RECORD
                sameDayBefore >= prompt.dailyPromptLimit -> SilentReason.DAILY_LIMIT
                prompt.isQuiet(start.atZone(WARSAW_ZONE).toLocalTime()) -> SilentReason.QUIET_HOURS
                Duration.between(start, clock.instant()) > MAX_PROMPT_AGE -> SilentReason.STALE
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
            /** Prefix of [Moment.detectorVersion] for the moments of the on-watch model (D-104). */
            const val MODEL_DETECTOR_PREFIX: String = "model:"

            /** SPEC §10.3: no second moment within 30 min of another one. */
            val COOLDOWN: Duration = Duration.ofMinutes(30)

            /**
             * The watch sends its pending 60 s batches together every 5 minutes ([WatchTiming.SEND_INTERVAL]).
             */
            val WATCH_SEND_INTERVAL: Duration = WatchTiming.SEND_INTERVAL

            /**
             * A prompt says "przed chwilą": an episode older than this when it is processed (a backlog after a
             * disconnect) is stored silently. 3 × [WATCH_SEND_INTERVAL]: a live episode arrives within one interval
             * plus the batch length, and one missed flush still prompts (W-005).
             */
            val MAX_PROMPT_AGE: Duration = WATCH_SEND_INTERVAL.multipliedBy(3)
        }
    }
