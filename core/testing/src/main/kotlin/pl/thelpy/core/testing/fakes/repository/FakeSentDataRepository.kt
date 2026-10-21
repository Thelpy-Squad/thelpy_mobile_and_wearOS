package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import pl.thelpy.core.data.repository.SentDataRepository
import pl.thelpy.core.data.repository.SentDataSummary

/** In-memory [SentDataRepository]; tests set [summaryFlow]. */
public class FakeSentDataRepository(
    initial: SentDataSummary = SentDataSummary(),
) : SentDataRepository {
    public val summaryFlow: MutableStateFlow<SentDataSummary> = MutableStateFlow(initial)
    override val summary: Flow<SentDataSummary> = summaryFlow
}
