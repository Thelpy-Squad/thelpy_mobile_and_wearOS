package pl.thelpy.app.debug.model

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.jvm.TestClock

/** The field test's MODEL survey after the ingest (D-104): it asks only while the field test is on. */
class ModelSurveyListenerTest {
    private val end = warsaw(2026, 11, 10, 12, 0)
    private val clock = TestClock(end.plusSeconds(60))
    private val poster = RecordingSurveyPromptPoster()
    private val settings =
        FakeSettingsRepository(AppSettings(consents = Consents(notifications = true, sensorData = true)))

    private fun listener(repository: FakeArousalTestRepository): ModelSurveyListener =
        ModelSurveyListener(
            repository,
            ModelPromptEvaluator(
                repository,
                InMemoryModelSettingsStore(),
                settings,
                FakeConfigRepository(),
                poster,
                clock,
                clock,
            ),
        )

    private suspend fun FakeArousalTestRepository.storeBurst() =
        storeVerdicts(
            listOf(end.minusSeconds(60), end.minusSeconds(30), end).map { modelVerdict(it, fired = true) },
        ).inserted

    @Test
    fun withTheFieldTestOnAKeptAlertGetsTheModelSurvey() =
        runTest {
            val repository = FakeArousalTestRepository()

            listener(repository).onVerdictsStored(repository.storeBurst())

            assertEquals(listOf("model-${end.toEpochMilli()}"), poster.shown)
        }

    @Test
    fun withTheFieldTestOffNoSurveyIsAsked() =
        runTest {
            val repository = FakeArousalTestRepository(enabled = false)

            listener(repository).onVerdictsStored(repository.storeBurst())

            assertTrue(poster.shown.isEmpty())
        }
}
