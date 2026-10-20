package pl.thelpy.core.testing

import app.cash.turbine.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.testing.SampleCounterViewModel.Effect
import pl.thelpy.core.testing.SampleCounterViewModel.Event
import pl.thelpy.core.testing.SampleCounterViewModel.UiState

/** Sample ViewModel test (T-008): MainDispatcherRule + Turbine + runTest on the rule's scheduler. */
class SampleViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadingThenContent() =
        runTest(mainDispatcherRule.testDispatcher) {
            val source = MutableStateFlow<Int?>(null)
            val viewModel = SampleCounterViewModel(source)

            viewModel.uiState.test {
                assertEquals(UiState.Loading, awaitItem())
                source.value = 0
                assertEquals(UiState.Content(0), awaitItem())
                viewModel.onEvent(Event.Increment)
                assertEquals(UiState.Content(1), awaitItem())
            }
        }

    @Test
    fun effectIsEmittedOnce() =
        runTest(mainDispatcherRule.testDispatcher) {
            val viewModel = SampleCounterViewModel(MutableStateFlow(0))

            viewModel.effect.test {
                repeat(SampleCounterViewModel.TARGET + 1) { viewModel.onEvent(Event.Increment) }
                assertEquals(Effect.Reached(SampleCounterViewModel.TARGET), awaitItem())
                expectNoEvents()
            }
        }
}
