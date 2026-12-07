package pl.thelpy.app.debug.model

import kotlinx.coroutines.flow.first
import pl.thelpy.core.data.repository.ArousalTestRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

// The per-person offset of the MODEL prompts (arousal test, debug only): the phone fits it once, on the first labelled
// surveys, and stores the fit, so the verdict retention cannot change it later. The fit itself is the pure
// PersonalOffset; this class reads the survey rows and the verdicts, and decides when the fit is ready and stored.

/** The per-person offset's state: the labelled surveys so far, and the fit once there are enough of them. */
internal sealed interface PersonalStatus {
    val labelled: Int

    /** Fewer than [PersonalOffset.N_SURVEYS] labelled surveys: nothing is fitted yet. */
    data class Collecting(
        override val labelled: Int,
    ) : PersonalStatus

    /** Fitted on the first surveys, but the fit waits until [readyAt]: the watch's last verdicts may arrive late. */
    data class Pending(
        override val labelled: Int,
        val readyAt: Instant,
    ) : PersonalStatus

    /** The offset is frozen: [used] surveys had a verdict in their window, and the fit time is [fitTime]. */
    data class Fitted(
        override val labelled: Int,
        val used: Int,
        val offset: Double,
        val fitTime: Instant,
    ) : PersonalStatus
}

/**
 * The status of the per-person offset, fitting and storing it the first time it is ready (debug only). The stored fit
 * is dropped only when the labelled surveys it was fitted on are gone (delete-all); otherwise it never changes.
 */
@Singleton
internal class PersonalOffsetSource
    @Inject
    constructor(
        private val arousalTest: ArousalTestRepository,
        private val modelSettings: ModelSettingsStore,
        private val clock: Clock,
    ) {
        /** The status now. Once the fit is ready and stored, every later call returns it from the store. */
        @Suppress("ReturnCount") // One return per state of the status, in the order of the spec.
        suspend fun status(): PersonalStatus {
            val surveys = arousalTest.allResponses().map(PersonalOffset::survey)
            val labelled = PersonalOffset.labelled(surveys)
            val stored = modelSettings.personalFit.first()
            if (stored != null) {
                if (labelled.size >= PersonalOffset.N_SURVEYS) {
                    return PersonalStatus.Fitted(
                        labelled = labelled.size,
                        used = stored.used,
                        offset = stored.offset,
                        fitTime = Instant.ofEpochMilli(stored.fitTimeMs),
                    )
                }
                // The surveys are gone (delete-all), so the fit they gave is gone with them.
                modelSettings.savePersonalFit(null)
            }
            if (labelled.size < PersonalOffset.N_SURVEYS) return PersonalStatus.Collecting(labelled.size)

            val fit =
                PersonalOffset.fit(
                    surveys,
                    logitSteps(labelled.take(PersonalOffset.N_SURVEYS)),
                )
            val fitTime = fit.fitTimeMs?.let(Instant::ofEpochMilli) ?: return PersonalStatus.Collecting(labelled.size)
            val readyAt = fitTime.plus(SETTLE)
            if (clock.instant() < readyAt) return PersonalStatus.Pending(labelled.size, readyAt)
            modelSettings.savePersonalFit(StoredPersonalFit(fit.offset, fitTime.toEpochMilli(), fit.used))
            return PersonalStatus.Fitted(labelled.size, fit.used, fit.offset, fitTime)
        }

        /** The logits of the on-wrist verdicts with a probability in the hit window of each survey, once per time. */
        private suspend fun logitSteps(surveys: List<PersonalSurvey>): List<LogitStep> =
            surveys
                .mapNotNull { it.refAtMs }
                .flatMap { refAtMs ->
                    arousalTest.verdictsBetween(
                        Instant.ofEpochMilli(refAtMs - PersonalOffset.HIT_BEFORE_MS),
                        Instant.ofEpochMilli(refAtMs + PersonalOffset.HIT_AFTER_MS + 1),
                    )
                }.filter { it.onWrist }
                .mapNotNull { verdict ->
                    verdict.probability?.let { LogitStep(verdict.t.toEpochMilli(), PersonalOffset.logit(it)) }
                }.distinctBy { it.tMs }

        companion object {
            /** The fit waits this long after its fit time: the watch sends its verdicts in batches. */
            val SETTLE: Duration = Duration.ofHours(1)
        }
    }
