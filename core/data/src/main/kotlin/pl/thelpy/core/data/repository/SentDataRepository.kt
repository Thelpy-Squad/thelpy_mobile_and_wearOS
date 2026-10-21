package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import pl.thelpy.core.database.ThelpyDatabase
import javax.inject.Inject

/**
 * What has left the phone so far (P30 "Co jest wysyłane", T-073), counted from the outbox history. Only the allowed
 * outbound data (CLAUDE.md) can appear here: task completions, moment counters and notes the patient shared.
 */
public data class SentDataSummary(
    /** Task completions the server has received (or rejected for good, D-026). */
    val taskCompletions: Int = 0,
    /** Days whose moment counters (date × part of day × source, no content) were sent. */
    val momentCounterDays: Int = 0,
    /** Notes the patient shared on session day. */
    val sharedNotes: Int = 0,
) {
    val isEmpty: Boolean get() = taskCompletions == 0 && momentCounterDays == 0 && sharedNotes == 0
}

public interface SentDataRepository {
    public val summary: Flow<SentDataSummary>
}

internal class OutboxSentDataRepository
    @Inject
    constructor(
        database: ThelpyDatabase,
    ) : SentDataRepository {
        private val dao = database.sentHistoryDao()

        override val summary: Flow<SentDataSummary> =
            combine(
                dao.observeSentTaskCompletions(),
                dao.observeSentMomentCounterDays(),
                dao.observeSharedNotes(),
            ) { completions, counterDays, notes ->
                SentDataSummary(taskCompletions = completions, momentCounterDays = counterDays, sharedNotes = notes)
            }.distinctUntilChanged()
    }
