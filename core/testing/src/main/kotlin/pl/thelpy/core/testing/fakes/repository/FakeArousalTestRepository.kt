package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant

/**
 * In-memory [ArousalTestRepository] that records what the app asked it to write: the ALERT and RANDOM prompts, the
 * answers, the battery readings. Writes do nothing while [enabled] is `false`, as in the real repository. The battery
 * throttle is not applied here (the real one is tested on its own).
 */
@Suppress("TooManyFunctions") // Fake of every repository method.
public class FakeArousalTestRepository(
    override val enabled: Boolean = true,
) : ArousalTestRepository {
    /** Survey rows by id. */
    public val responses: MutableStateFlow<Map<String, SurveyResponse>> = MutableStateFlow(emptyMap())

    /** Moment ids of the ALERT prompts, in order. */
    public val alertPrompts: MutableList<String> = mutableListOf()

    /** Row ids of the RANDOM prompts, in order. */
    public val randomPrompts: MutableList<String> = mutableListOf()

    public val batteries: MutableList<BatterySample> = mutableListOf()

    public val rawFiles: MutableList<RawWatchFile> = mutableListOf()

    override fun observeResponse(id: String): Flow<SurveyResponse?> = responses.map { it[id] }

    override suspend fun responseForMoment(momentId: String): SurveyResponse? =
        responses.value.values.firstOrNull { it.momentId == momentId }

    override suspend fun onAlertPrompted(
        momentId: String,
        momentStartedAt: Instant,
    ) {
        if (!enabled) return
        alertPrompts += momentId
        put(
            SurveyResponse(
                id = "moment-$momentId",
                trigger = SurveyTrigger.ALERT,
                momentId = momentId,
                scheduledAt = momentStartedAt,
                promptedAt = momentStartedAt,
                answeredAt = null,
                updatedAt = null,
                arousal = null,
                valence = null,
            ),
        )
    }

    override suspend fun onRandomPrompted(
        id: String,
        scheduledAt: Instant,
    ): String {
        if (enabled) {
            randomPrompts += id
            put(
                SurveyResponse(
                    id = id,
                    trigger = SurveyTrigger.RANDOM,
                    momentId = null,
                    scheduledAt = scheduledAt,
                    promptedAt = scheduledAt,
                    answeredAt = null,
                    updatedAt = null,
                    arousal = null,
                    valence = null,
                ),
            )
        }
        return id
    }

    override suspend fun answerForMoment(
        momentId: String,
        arousal: Int,
        valence: Int,
    ) {
        if (!enabled) return
        val row = responses.value.values.firstOrNull { it.momentId == momentId } ?: return
        answered(row, arousal, valence)
    }

    override suspend fun answer(
        id: String,
        arousal: Int,
        valence: Int,
    ) {
        if (!enabled) return
        val row = responses.value[id] ?: return
        answered(row, arousal, valence)
    }

    override suspend fun allResponses(): List<SurveyResponse> = responses.value.values.toList()

    override suspend fun recordBattery(
        level: Int,
        charging: Boolean,
    ) {
        if (enabled) batteries += BatterySample(Instant.EPOCH, level, charging)
    }

    override suspend fun batteryBetween(
        from: Instant,
        until: Instant,
    ): List<BatterySample> = batteries.filter { it.ts >= from && it.ts < until }

    override suspend fun rawFilesBetween(
        from: Instant,
        until: Instant,
    ): List<RawWatchFile> = rawFiles.filter { it.windowStart >= from && it.windowStart < until }

    override suspend fun deleteDataBefore(cutoff: Instant): Int {
        if (!enabled) return 0
        val before = rawFiles.filter { it.windowStart < cutoff }
        rawFiles.removeAll(before)
        return before.size
    }

    private fun put(row: SurveyResponse) {
        responses.value = responses.value + (row.id to row)
    }

    private fun answered(
        row: SurveyResponse,
        arousal: Int,
        valence: Int,
    ) {
        val now = Instant.EPOCH
        put(row.copy(arousal = arousal, valence = valence, answeredAt = row.answeredAt ?: now, updatedAt = now))
    }
}
