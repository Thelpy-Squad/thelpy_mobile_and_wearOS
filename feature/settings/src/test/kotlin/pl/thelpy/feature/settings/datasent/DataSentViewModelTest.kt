package pl.thelpy.feature.settings.datasent

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.data.repository.SentDataSummary
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeSentDataRepository

class DataSentViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val sent = FakeSentDataRepository()
    private val viewModel by lazy { DataSentViewModel(sent) }

    @Test
    fun followsTheOutboxHistory() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                assertEquals(DataSentUiState.Content(SentDataSummary()), awaitItem())
                val later = SentDataSummary(taskCompletions = 2, momentCounterDays = 1, sharedNotes = 0)
                sent.summaryFlow.value = later
                assertEquals(DataSentUiState.Content(later), awaitItem())
            }
        }
}
