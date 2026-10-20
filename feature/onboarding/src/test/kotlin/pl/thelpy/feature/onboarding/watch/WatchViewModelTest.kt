package pl.thelpy.feature.onboarding.watch

import app.cash.turbine.test
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.WatchConnection
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeWatchRepository

/** T-043: P06 searching → connected (model name) / no watch after the timeout; search again. */
internal class WatchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val watch = FakeWatchRepository()

    @Test
    fun connectedWatchShowsItsModel() =
        runTest(mainDispatcherRule.testDispatcher) {
            watch.connectionFlow.value = WatchConnection.Connected("Galaxy Watch8")

            WatchViewModel(watch).uiState.test {
                assertEquals(WatchUiState.Connected("Galaxy Watch8"), awaitItem())
            }
        }

    @Test
    fun noWatchIsReportedAfterTheTimeoutAndSearchAgainRestarts() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = WatchViewModel(watch)

            viewModel.uiState.test {
                assertEquals(WatchUiState.Searching, awaitItem())
                advanceTimeBy(WatchViewModel.SEARCH_TIMEOUT_MS - 1)
                expectNoEvents()
                advanceTimeBy(2)
                assertEquals(WatchUiState.NotFound, awaitItem())

                viewModel.onEvent(WatchEvent.SearchAgain)
                assertEquals(WatchUiState.Searching, awaitItem())

                watch.connectionFlow.value = WatchConnection.Connected("Galaxy Watch9")
                assertEquals(WatchUiState.Connected("Galaxy Watch9"), awaitItem())
            }
        }

    @Test
    fun watchConnectingAfterTheTimeoutIsShown() =
        runTest(mainDispatcherRule.testDispatcher) {
            WatchViewModel(watch).uiState.test {
                assertEquals(WatchUiState.Searching, awaitItem())
                advanceTimeBy(WatchViewModel.SEARCH_TIMEOUT_MS + 1)
                assertEquals(WatchUiState.NotFound, awaitItem())

                watch.connectionFlow.value = WatchConnection.Connected("Galaxy Watch8")
                assertEquals(WatchUiState.Connected("Galaxy Watch8"), awaitItem())
                // Disconnected again (e.g. out of range): no-watch state, not searching forever.
                watch.connectionFlow.value = WatchConnection.Disconnected
                assertEquals(WatchUiState.NotFound, awaitItem())
            }
        }
}
