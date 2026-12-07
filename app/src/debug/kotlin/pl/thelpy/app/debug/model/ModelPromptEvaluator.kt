package pl.thelpy.app.debug.model

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.app.debug.daychart.MODEL_THRESHOLD
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.di.SystemClock
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.MomentPromptSettings
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** What the evaluator decided about one message. The first check that fails names the outcome. */
internal enum class ModelPromptOutcome {
    /** "Powiadomienia modelu" is off. */
    OFF,

    /**
     * No verdict the message inserted is on the wrist and within [ModelPromptEvaluator.FRESHNESS] of now: a resent
     * message, a late or backlog one, or one with off-wrist verdicts only.
     */
    NO_CANDIDATE,

    /** The enabled filters keep none of the candidates as an alert. */
    NOT_AN_ALERT,

    /** The newest kept alert falls into the quiet hours of the moment prompt settings. */
    QUIET_HOURS,

    /**
     * The alert's Warsaw day already has `dailyPromptLimit` MODEL prompts. Checked only with the daily-limit switch on.
     */
    DAILY_LIMIT,

    /**
     * A survey prompt of any trigger was posted less than [ModelPromptEvaluator.PROMPT_COOLDOWN] ago. Checked only with
     * the survey-gap switch on.
     */
    COOLDOWN,

    /** No notification consent, or the system does not allow posting. */
    NOTIFICATIONS_OFF,

    /** The row for this verdict exists already: it was prompted before. */
    ALREADY_PROMPTED,

    /** The survey notification was posted for the verdict. */
    PROMPTED,
}

/**
 * Decides whether a message gets a MODEL survey notification (spec §5.5, debug field test). The candidates are the
 * verdicts the message inserted that are on the wrist and within [FRESHNESS] of now. The enabled filters run over the
 * on-wrist verdicts up to the newest candidate (every filter is causal, so one pass serves all candidates), and the
 * newest kept alert is the only one that goes on to the remaining checks: at most one prompt per message. Quiet hours,
 * the daily limit and the 30-min gap are checked in the order of [decide]; the daily limit and the gap only with their
 * switch on, quiet hours always. With the personal switch on and a fitted offset, the on-wrist steps are personalised
 * ([PersonalOffsetSource]) before the filters. `onlyRecordMode` and the MOMENTS widget do not apply: they are about
 * moments, and a MODEL prompt is not one. Exceptions propagate; the ingest guards the call.
 *
 * Known limit: a verdict that arrives after a later one (out of order, e.g. the step t−30 s delivered after t) can make
 * t look like a rising edge that it would not be with the full history. There is deliberately no delay to wait for
 * stragglers.
 */
@Singleton
// ReturnCount: one return per check, in the order of the spec. LongParameterList: the app clock and the real clock.
@Suppress("ReturnCount", "LongParameterList")
internal class ModelPromptEvaluator
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val modelSettings: ModelSettingsStore,
        private val personal: PersonalOffsetSource,
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        private val poster: SurveyPromptPoster,
        private val clock: Clock,
        @param:SystemClock private val systemClock: Clock,
    ) {
        // Messages arrive one after another and each decision reads, then writes: one evaluation at a time.
        private val mutex = Mutex()

        /** Decides about the verdicts [inserted] by one message, as the store reported them (oldest first or not). */
        suspend fun evaluate(inserted: List<Instant>): ModelPromptOutcome = mutex.withLock { decide(inserted) }

        private suspend fun decide(inserted: List<Instant>): ModelPromptOutcome {
            val switches = modelSettings.switches.first()
            if (!switches.notifications) return ModelPromptOutcome.OFF
            // Freshness is judged on the phone's real time: a debug clock offset must not drop a real verdict.
            val candidates = freshOnWristVerdicts(inserted, systemClock.instant())
            if (candidates.isEmpty()) return ModelPromptOutcome.NO_CANDIDATE

            // The candidates are oldest first, so the history ends at the newest one and the last kept is the newest.
            val history =
                arousalTest.verdictsBetween(
                    candidates.first().t.minus(LOOKBACK),
                    candidates.last().t.plusMillis(1),
                )
            val steps = if (switches.personal) personalSteps(history) else history.onWristSteps()
            val alerts = ModelFilters.alerts(steps, switches.filters()).toSet()
            val kept = candidates.filter { it.t.toEpochMilli() in alerts }
            val latest = kept.lastOrNull()
            if (latest == null) return ModelPromptOutcome.NOT_AN_ALERT

            val settings = settingsRepository.settings.first()
            val prompt = MomentPromptSettings.resolve(settings, configRepository.config.first()?.momentDefaults)
            if (prompt.isQuiet(latest.t.atZone(WARSAW_ZONE).toLocalTime())) return ModelPromptOutcome.QUIET_HOURS

            val day = latest.t.warsawDate()
            val dayStart = day.atStartOfDay(WARSAW_ZONE).toInstant()
            val nextDayStart = day.plusDays(1).atStartOfDay(WARSAW_ZONE).toInstant()
            if (switches.dailyLimit &&
                arousalTest.modelPromptsBetween(dayStart, nextDayStart) >= prompt.dailyPromptLimit
            ) {
                return ModelPromptOutcome.DAILY_LIMIT
            }

            // Read only with the survey gap on. The cooldown compares app times: the prompts it reads were stored with
            // the app clock.
            val last = if (switches.surveyGap) arousalTest.lastPromptedAt() else null
            if (last != null && clock.instant() < last.plus(PROMPT_COOLDOWN)) return ModelPromptOutcome.COOLDOWN
            if (!settings.consents.notifications || !poster.canPost()) return ModelPromptOutcome.NOTIFICATIONS_OFF

            // The row first, then the notification: a crash in between leaves a row without a notification, never two.
            if (!arousalTest.onModelPrompted(latest.t)) return ModelPromptOutcome.ALREADY_PROMPTED
            poster.showSurveyPrompt("model-${latest.t.toEpochMilli()}")
            return ModelPromptOutcome.PROMPTED
        }

        /**
         * The on-wrist steps with the per-person offset applied after its fit time, once the offset is fitted. Read
         * only with the personal switch on.
         */
        private suspend fun personalSteps(history: List<ModelVerdict>): List<FilterStep> {
            val steps = history.onWristSteps()
            val status = personal.status() as? PersonalStatus.Fitted ?: return steps
            val fit = PersonalFit(status.labelled, status.used, status.offset, status.fitTime.toEpochMilli())
            return PersonalOffset.personalise(steps, fit, MODEL_THRESHOLD)
        }

        /** The verdicts [inserted] on the wrist and within [FRESHNESS] of [now] (either side), oldest first. */
        private suspend fun freshOnWristVerdicts(
            inserted: List<Instant>,
            now: Instant,
        ): List<ModelVerdict> {
            if (inserted.isEmpty()) return emptyList()
            val times = inserted.toSet()
            return arousalTest
                .verdictsBetween(inserted.min(), inserted.max().plusMillis(1))
                .filter { it.t in times && it.onWrist && Duration.between(it.t, now).abs() <= FRESHNESS }
        }

        companion object {
            /**
             * A verdict notifies only when it lies within 5 min of now, by the phone's real time: a late or backlog one
             * never asks, and neither does one from a watch clock more than 5 min ahead.
             */
            val FRESHNESS: Duration = Duration.ofMinutes(5)

            /** How far back the filters look: mute and persistence need the verdicts before the newest one. */
            val LOOKBACK: Duration = Duration.ofHours(24)

            /**
             * No MODEL prompt within this time after any survey prompt of any trigger. Only with the survey-gap switch
             * on.
             */
            val PROMPT_COOLDOWN: Duration = Duration.ofMinutes(30)
        }
    }
