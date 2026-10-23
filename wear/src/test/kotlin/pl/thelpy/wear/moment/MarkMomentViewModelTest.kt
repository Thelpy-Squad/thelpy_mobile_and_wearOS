package pl.thelpy.wear.moment

import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import pl.thelpy.core.model.MomentMarkEvent
import pl.thelpy.wear.link.MarkResult
import java.time.Instant
import java.util.UUID

/** W-008: the tile activity marks once, confirms whether the mark was sent or queued, then finishes. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class MarkMomentViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun marksOnceShowsSavedAndFinishesAfterTheConfirmation() =
        runTest(dispatcher) {
            val done = CompletableDeferred<MarkResult>()
            var calls = 0
            val viewModel =
                MarkMomentViewModel {
                    calls++
                    done.await()
                }

            viewModel.effects.test {
                runCurrent()
                assertEquals(MarkMomentUiState.Saving, viewModel.state.value)
                assertEquals(1, calls)

                done.complete(MarkResult(MARK, sent = true))
                runCurrent()
                assertEquals(MarkMomentUiState.Saved, viewModel.state.value)

                advanceTimeBy(MarkMomentViewModel.CONFIRMATION_MILLIS - 1)
                expectNoEvents()
                assertEquals(MarkMomentEffect.Finish, awaitItem())
            }
            assertEquals(1, calls)
        }

    @Test
    fun aQueuedMarkIsConfirmedToo() =
        runTest(dispatcher) {
            val viewModel = MarkMomentViewModel { MarkResult(MARK, sent = false) }

            viewModel.effects.test {
                runCurrent()
                assertEquals(MarkMomentUiState.Saved, viewModel.state.value)
                assertEquals(MarkMomentEffect.Finish, awaitItem())
            }
        }

    private companion object {
        val MARK = MomentMarkEvent(id = UUID(0, 1), ts = Instant.parse("2026-10-23T10:15:00Z"))
    }
}
