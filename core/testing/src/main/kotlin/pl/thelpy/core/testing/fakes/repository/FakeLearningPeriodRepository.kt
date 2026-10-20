package pl.thelpy.core.testing.fakes.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import pl.thelpy.core.data.repository.LearningPeriodRepository
import pl.thelpy.core.model.LearningPeriod

/** In-memory [LearningPeriodRepository]: set [stateFlow] to the state the test needs. */
public class FakeLearningPeriodRepository(
    initial: LearningPeriod = LearningPeriod.NotStarted,
) : LearningPeriodRepository {
    public val stateFlow: MutableStateFlow<LearningPeriod> = MutableStateFlow(initial)
    override val state: Flow<LearningPeriod> = stateFlow

    override suspend fun current(): LearningPeriod = stateFlow.value

    override suspend fun ensureStarted(): LearningPeriod = stateFlow.value
}
