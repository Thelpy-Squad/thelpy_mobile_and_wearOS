package pl.thelpy.app.debug.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant
import java.time.LocalDateTime

/** In-memory [ModelSettingsStore] for the decision, ingest and personal offset tests. */
internal class InMemoryModelSettingsStore(
    initial: ModelSwitches = ModelSwitches(notifications = true),
) : ModelSettingsStore {
    private val state = MutableStateFlow(initial)
    override val switches: Flow<ModelSwitches> = state

    private val storedFit = MutableStateFlow<StoredPersonalFit?>(null)
    override val personalFit: Flow<StoredPersonalFit?> = storedFit

    override suspend fun update(transform: (ModelSwitches) -> ModelSwitches) {
        state.update(transform)
    }

    override suspend fun savePersonalFit(fit: StoredPersonalFit?) {
        storedFit.value = fit
    }
}

/**
 * An answered RANDOM survey of [refAt] (its planned time) with the arousal slider at [arousal], answered at
 * [answeredAt] (two minutes after the prompt by default).
 */
internal fun answeredRandomSurvey(
    index: Int,
    refAt: Instant,
    arousal: Int = 70,
    answeredAt: Instant? = refAt.plusSeconds(ANSWER_DELAY_SECONDS),
): SurveyResponse =
    SurveyResponse(
        id = "random-$index",
        trigger = SurveyTrigger.RANDOM,
        momentId = null,
        scheduledAt = refAt,
        promptedAt = refAt,
        answeredAt = answeredAt,
        updatedAt = answeredAt,
        arousal = arousal,
        valence = 50,
    )

private const val ANSWER_DELAY_SECONDS = 120L

/** Records every survey notification the decision asks for; [allowed] stands for the system's permission. */
internal class RecordingSurveyPromptPoster(
    var allowed: Boolean = true,
) : SurveyPromptPoster {
    val shown = mutableListOf<String>()

    override fun canPost(): Boolean = allowed

    override fun showSurveyPrompt(surveyId: String) {
        shown += surveyId
    }
}

/**
 * A verdict as the watch sends it: a probability only when worn, the fire decision as the watch made it, on the wrist
 * unless [onWrist] says otherwise.
 */
internal fun modelVerdict(
    t: Instant,
    fired: Boolean = false,
    worn: Boolean = true,
    onWrist: Boolean = true,
    motion: Double? = null,
): ModelVerdict =
    ModelVerdict(
        t = t,
        probability = if (worn) 0.5 else null,
        fired = fired,
        worn = worn,
        onWrist = onWrist,
        imputed = 0,
        motion = motion,
        modelId = "app_field",
        modelVersion = "step7-2026-11-25",
        computeMs = 10,
        receivedAt = t,
    )

/** The instant of a Warsaw wall-clock time; test times are on the 30 s grid. */
internal fun warsaw(
    year: Int,
    month: Int,
    day: Int,
    hour: Int,
    minute: Int,
    second: Int = 0,
): Instant =
    LocalDateTime
        .of(year, month, day, hour, minute, second)
        .atZone(WARSAW_ZONE)
        .toInstant()
