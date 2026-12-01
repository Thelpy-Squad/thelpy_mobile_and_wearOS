package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import pl.thelpy.core.data.repository.ArousalTestRepository
import pl.thelpy.core.data.repository.VerdictStoreResult
import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.ModelVerdict
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.RawWatchFileTotals
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import java.time.Instant

/**
 * In-memory [ArousalTestRepository] that records what the app asked it to write: the ALERT, RANDOM and MODEL prompts,
 * the answers, the battery readings and the model verdicts. Writes do nothing while [enabled] is `false`, as in the
 * real repository, except the model verdicts (D-104). The battery throttle is not applied here (the real one is
 * tested on its own).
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

    /**
     * The watch model verdicts by their window end `t`. Reads sort by `t`. Stored as given: there is no clock here, so
     * `receivedAt` is not set by the store.
     */
    public val verdicts: MutableStateFlow<Map<Instant, ModelVerdict>> = MutableStateFlow(emptyMap())

    /** Window ends (`t`) of the MODEL prompts, in order. */
    public val modelPrompts: MutableList<Instant> = mutableListOf()

    /**
     * The raw watch files. The other methods read them, and [rawFilesFlow] (which the observing methods read) follows
     * every change made through this list, so one source serves both.
     */
    public val rawFilesFlow: MutableStateFlow<List<RawWatchFile>> = MutableStateFlow(emptyList())

    public val rawFiles: MutableList<RawWatchFile> =
        PublishingList(mutableListOf()) { rawFilesFlow.value = it }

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

    override suspend fun storeVerdicts(verdicts: List<ModelVerdict>): VerdictStoreResult {
        if (verdicts.isEmpty()) return VerdictStoreResult.NONE
        val stored = this.verdicts.value.toMutableMap()
        val inserted = verdicts.filterNot { stored.containsKey(it.t) }.map { it.t }.distinct()
        verdicts.forEach { stored.putIfAbsent(it.t, it) }
        this.verdicts.value = stored
        return VerdictStoreResult(handled = verdicts.map { it.t }.distinct(), inserted = inserted)
    }

    override fun observeVerdictsFrom(from: Instant): Flow<List<ModelVerdict>> =
        verdicts.map { stored -> stored.values.filter { it.t >= from }.sortedBy { it.t } }

    override fun observeLatestVerdict(): Flow<ModelVerdict?> =
        verdicts.map { stored -> stored.values.maxByOrNull { it.t } }

    override suspend fun latestVerdict(): ModelVerdict? = verdicts.value.values.maxByOrNull { it.t }

    override suspend fun verdictsBetween(
        from: Instant,
        until: Instant,
    ): List<ModelVerdict> =
        verdicts.value.values
            .filter { it.t >= from && it.t < until }
            .sortedBy { it.t }

    /** The MODEL row is `model-<t epoch ms>` with `promptedAt = t`, as the other prompts here use their own time. */
    override suspend fun onModelPrompted(t: Instant): Boolean {
        val id = "model-${t.toEpochMilli()}"
        if (!enabled || responses.value.containsKey(id)) return false
        modelPrompts += t
        put(
            SurveyResponse(
                id = id,
                trigger = SurveyTrigger.MODEL,
                momentId = null,
                scheduledAt = t,
                promptedAt = t,
                answeredAt = null,
                updatedAt = null,
                arousal = null,
                valence = null,
            ),
        )
        return true
    }

    override suspend fun lastPromptedAt(): Instant? =
        responses.value.values
            .mapNotNull { it.promptedAt }
            .maxOrNull()

    override suspend fun modelPromptsBetween(
        from: Instant,
        until: Instant,
    ): Int =
        responses.value.values.count { row ->
            val at = row.scheduledAt
            row.trigger == SurveyTrigger.MODEL && row.promptedAt != null && at != null && at >= from && at < until
        }

    override suspend fun deleteDataBefore(cutoff: Instant): Int {
        if (!enabled) return 0
        val before = rawFiles.filter { it.windowStart < cutoff }
        rawFiles.removeAll(before)
        val verdictsBefore = verdicts.value.filterKeys { it < cutoff }
        verdicts.value = verdicts.value - verdictsBefore.keys
        return before.size + verdictsBefore.size
    }

    override fun observeRawFileTotals(): Flow<RawWatchFileTotals> =
        rawFilesFlow.map { files ->
            RawWatchFileTotals(
                count = files.size,
                bytes = files.sumOf { it.bytes },
                lastReceivedAt = files.maxOfOrNull { it.receivedAt },
            )
        }

    override fun observeLatestRawFiles(limit: Int): Flow<List<RawWatchFile>> =
        rawFilesFlow.map { files -> files.sortedByDescending { it.receivedAt }.take(limit) }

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

/**
 * A list that hands its whole content to [onChange] after each change made through its mutators (add, remove, set,
 * clear, ...), so a flow can follow a list that tests write with `+=`. Removal through an iterator is not published.
 */
@Suppress("TooManyFunctions") // One override per mutator of a list, each publishes.
private class PublishingList(
    private val items: MutableList<RawWatchFile>,
    private val onChange: (List<RawWatchFile>) -> Unit,
) : MutableList<RawWatchFile> by items {
    override fun add(element: RawWatchFile): Boolean = items.add(element).also { publish() }

    override fun add(
        index: Int,
        element: RawWatchFile,
    ) {
        items.add(index, element)
        publish()
    }

    override fun addAll(elements: Collection<RawWatchFile>): Boolean = items.addAll(elements).also { publish() }

    override fun addAll(
        index: Int,
        elements: Collection<RawWatchFile>,
    ): Boolean = items.addAll(index, elements).also { publish() }

    override fun remove(element: RawWatchFile): Boolean = items.remove(element).also { publish() }

    override fun removeAll(elements: Collection<RawWatchFile>): Boolean = items.removeAll(elements).also { publish() }

    override fun retainAll(elements: Collection<RawWatchFile>): Boolean = items.retainAll(elements).also { publish() }

    override fun removeAt(index: Int): RawWatchFile = items.removeAt(index).also { publish() }

    override fun set(
        index: Int,
        element: RawWatchFile,
    ): RawWatchFile = items.set(index, element).also { publish() }

    override fun clear() {
        items.clear()
        publish()
    }

    private fun publish() = onChange(items.toList())
}
