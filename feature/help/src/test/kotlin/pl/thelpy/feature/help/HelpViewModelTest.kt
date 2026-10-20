package pl.thelpy.feature.help

import app.cash.turbine.test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.data.repository.HelplineRepository
import pl.thelpy.core.model.Helpline
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeHelplineRepository

/** T-034: P28 lists the helplines with 112 first and turns taps into dial / browser effects. */
class HelpViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val helplines = FakeHelplineRepository(HelpPreviewData.bundled)

    private suspend fun HelpViewModel.content(): HelpUiState {
        var result: HelpUiState? = null
        uiState.test {
            var state = awaitItem()
            if (state == HelpUiState.Loading) state = awaitItem()
            result = state
            cancelAndIgnoreRemainingEvents()
        }
        return requireNotNull(result)
    }

    @Test
    fun showsTheListWithTheEmphasizedNumberFirst() =
        runTest {
            // Shuffled input: the emphasized 112 still comes first, the rest by order.
            helplines.helplinesFlow.value = HelpPreviewData.bundled.reversed()

            val state = HelpViewModel(helplines).content() as HelpUiState.Content

            assertEquals(listOf("112", "116 123", "800 70 22 22", "116 111"), state.helplines.map { it.number })
        }

    @Test
    fun emptyOrFailingListFallsBackToTheEmergencyNumber() =
        runTest {
            helplines.helplinesFlow.value = emptyList()
            assertEquals(HelpUiState.Error, HelpViewModel(helplines).content())

            val failing =
                object : HelplineRepository {
                    override val helplines: Flow<List<Helpline>> = flow { error("unreadable") }
                }
            assertEquals(HelpUiState.Error, HelpViewModel(failing).content())
        }

    @Test
    fun callAndChatBecomeEffects() =
        runTest {
            val viewModel = HelpViewModel(helplines)

            viewModel.effects.test {
                viewModel.onEvent(HelpEvent.Call("116 123"))
                assertEquals(HelpEffect.Dial("116 123"), awaitItem())

                viewModel.onEvent(HelpEvent.OpenChat(HelpPreviewData.bundled[1]))
                assertEquals(HelpEffect.OpenUrl("https://116sos.pl"), awaitItem())

                // Only web links from the config are opened; a helpline without chat does nothing.
                viewModel.onEvent(HelpEvent.OpenChat(HelpPreviewData.bundled[1].copy(chatUrl = "intent://x")))
                viewModel.onEvent(HelpEvent.OpenChat(HelpPreviewData.bundled[0]))
                viewModel.onEvent(HelpEvent.Back)
                expectNoEvents()
            }
        }
}
