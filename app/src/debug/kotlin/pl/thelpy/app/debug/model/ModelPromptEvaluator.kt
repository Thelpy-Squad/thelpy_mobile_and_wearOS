package pl.thelpy.app.debug.model

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.common.warsawDate
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SettingsRepository
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.MomentPromptSettings
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton

/** What the evaluator decided about the newest verdict. The first check that fails names the outcome. */
internal enum class ModelPromptOutcome {
    /** "Powiadomienia modelu" is off. */
    OFF,

    /** No verdict is stored yet. */
    NO_VERDICT,

    /** The newest verdict is more than [ModelPromptEvaluator.FRESHNESS] away from now: late or backlog, no prompt. */
    STALE,

    /** The newest verdict is off-wrist (spec §2.7): an off-wrist newest verdict never prompts. */
    OFF_WRIST,

    /** The enabled filters drop the newest verdict, so it is not an alert. */
    NOT_AN_ALERT,

    /** The verdict falls into the quiet hours of the moment prompt settings. */
    QUIET_HOURS,

    /** The verdict's Warsaw day already has `dailyPromptLimit` MODEL prompts. */
    DAILY_LIMIT,

    /** A survey prompt of any trigger was posted less than [ModelPromptEvaluator.PROMPT_COOLDOWN] ago. */
    COOLDOWN,

    /** No notification consent, or the system does not allow posting. */
    NOTIFICATIONS_OFF,

    /** The row for this verdict exists already: it was prompted before. */
    ALREADY_PROMPTED,

    /** The survey notification was posted for the verdict. */
    PROMPTED,
}

/**
 * Decides whether the newest model verdict gets a survey notification (spec §5.5, debug field test). Checks run in the
 * order of [evaluate]; the first failing one is the outcome. Only the newest verdict can prompt, and only when it is on
 * the wrist and the enabled filters keep it as an alert over the last [LOOKBACK] of on-wrist verdicts (spec §2.7).
 * `onlyRecordMode` and the MOMENTS widget do not apply: they are about moments, and a MODEL prompt is not one.
 * Exceptions propagate; the ingest guards the call.
 */
@Singleton
@Suppress("ReturnCount") // One return per check, in the order of the spec; each returns its outcome.
internal class ModelPromptEvaluator
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val modelSettings: ModelSettingsStore,
        private val settingsRepository: SettingsRepository,
        private val configRepository: ConfigRepository,
        private val poster: SurveyPromptPoster,
        private val clock: Clock,
    ) {
        // Verdicts of one message arrive together and the checks read, then write: one evaluation at a time.
        private val mutex = Mutex()

        suspend fun evaluate(): ModelPromptOutcome = mutex.withLock { decide() }

        private suspend fun decide(): ModelPromptOutcome {
            val switches = modelSettings.switches.first()
            if (!switches.notifications) return ModelPromptOutcome.OFF
            val latest = arousalTest.latestVerdict() ?: return ModelPromptOutcome.NO_VERDICT
            val now = clock.instant()
            if (Duration.between(latest.t, now).abs() > FRESHNESS) return ModelPromptOutcome.STALE
            if (!latest.onWrist) return ModelPromptOutcome.OFF_WRIST
            if (latest.t.toEpochMilli() !in
                keptAlerts(latest, switches.filters())
            ) {
                return ModelPromptOutcome.NOT_AN_ALERT
            }

            val settings = settingsRepository.settings.first()
            val prompt = MomentPromptSettings.resolve(settings, configRepository.config.first()?.momentDefaults)
            if (prompt.isQuiet(latest.t.atZone(WARSAW_ZONE).toLocalTime())) return ModelPromptOutcome.QUIET_HOURS

            val day = latest.t.warsawDate()
            val dayStart = day.atStartOfDay(WARSAW_ZONE).toInstant()
            val nextDayStart = day.plusDays(1).atStartOfDay(WARSAW_ZONE).toInstant()
            if (arousalTest.modelPromptsBetween(dayStart, nextDayStart) >= prompt.dailyPromptLimit) {
                return ModelPromptOutcome.DAILY_LIMIT
            }

            val last = arousalTest.lastPromptedAt()
            if (last != null && now < last.plus(PROMPT_COOLDOWN)) return ModelPromptOutcome.COOLDOWN
            if (!settings.consents.notifications || !poster.canPost()) return ModelPromptOutcome.NOTIFICATIONS_OFF

            // The row first, then the notification: a crash in between leaves a row without a notification, never two.
            if (!arousalTest.onModelPrompted(latest.t)) return ModelPromptOutcome.ALREADY_PROMPTED
            poster.showSurveyPrompt("model-${latest.t.toEpochMilli()}")
            return ModelPromptOutcome.PROMPTED
        }

        /** The alert times (epoch ms, oldest first) the [filters] keep, over the on-wrist verdicts up to [latest]. */
        private suspend fun keptAlerts(
            latest: ModelVerdict,
            filters: FilterSwitches,
        ): List<Long> {
            val verdicts = arousalTest.verdictsBetween(latest.t.minus(LOOKBACK), latest.t.plusMillis(1))
            return ModelFilters.alerts(verdicts.onWristSteps(), filters)
        }

        companion object {
            /** A verdict notifies only this close to now: a late or backlog one never asks, nor a clock ahead. */
            val FRESHNESS: Duration = Duration.ofMinutes(5)

            /** How far back the filters look: mute and persistence need the verdicts before the newest one. */
            val LOOKBACK: Duration = Duration.ofHours(24)

            /** No MODEL prompt within this time after any survey prompt of any trigger. */
            val PROMPT_COOLDOWN: Duration = Duration.ofMinutes(30)
        }
    }
