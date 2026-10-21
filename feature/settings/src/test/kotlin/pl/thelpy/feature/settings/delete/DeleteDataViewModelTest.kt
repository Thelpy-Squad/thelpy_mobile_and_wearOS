package pl.thelpy.feature.settings.delete

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeSessionRepository

class DeleteDataViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val session = FakeSessionRepository(SessionState.Linked("patient-27", "P-27"))
    private val viewModel by lazy { DeleteDataViewModel(session) }

    @Test
    fun deleteAsksTheServerAndKeepsDeletingUntilTheAppLeaves() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                assertEquals(DeleteDataUiState.Content(), awaitItem())
                viewModel.onEvent(DeleteDataEvent.Delete)
                assertEquals(DeleteDataUiState.Content(deleting = true), awaitItem())
                expectNoEvents()
            }
            assertEquals(listOf("all"), session.deleteCalls.calls)
            assertEquals(SessionState.SignedOut, session.stateFlow.value)
        }

    @Test
    fun serverFailureErasesNothingAndOffersRetryOrLocalOnly() =
        runTest(mainDispatcherRule.testDispatcher) {
            session.deleteFailure = AppError.Network()
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(DeleteDataEvent.Delete)
                assertEquals(DeleteDataUiState.Content(deleting = true), awaitItem())
                assertEquals(DeleteDataUiState.Content(serverFailed = true), awaitItem())
                assertEquals(SessionState.Linked("patient-27", "P-27"), session.stateFlow.value)

                viewModel.onEvent(DeleteDataEvent.DeleteLocalOnly)
                assertEquals(DeleteDataUiState.Content(deleting = true), awaitItem())
            }
            assertEquals(listOf("all", "local"), session.deleteCalls.calls)
            assertEquals(SessionState.SignedOut, session.stateFlow.value)
        }

    @Test
    fun tapsWhileDeletingAreIgnored() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(DeleteDataEvent.Delete)
                viewModel.onEvent(DeleteDataEvent.Delete)
                viewModel.onEvent(DeleteDataEvent.DeleteLocalOnly)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(listOf("all"), session.deleteCalls.calls)
        }
}
