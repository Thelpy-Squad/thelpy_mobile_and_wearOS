package pl.thelpy.feature.onboarding.linked

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.ConfigRefresh
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.TestData

/** T-031: P05 shows the therapist and the enabled pilot widgets from the config. */
internal class LinkedViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val persona =
        LinkedUiState.Content(
            therapistName = "Marta Wiśniewska",
            widgets = listOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES),
        )

    @Test
    fun cachedConfigIsShownWithoutRefresh() =
        runTest {
            val config = FakeConfigRepository(initial = TestData.config)

            LinkedViewModel(config).uiState.test {
                assertEquals(persona, awaitSettled())
            }
            assertEquals(0, config.refreshCalls.count)
        }

    @Test
    fun unknownAndReservedWidgetsAreLeftOut() =
        runTest {
            val widgets =
                linkedSetOf(
                    WidgetType.NOTES,
                    WidgetType.UNKNOWN,
                    WidgetType.INSIGHT,
                    WidgetType.MOMENTS,
                    WidgetType.EXERCISES,
                )
            val config = FakeConfigRepository(initial = TestData.config.copy(widgets = widgets))

            LinkedViewModel(config).uiState.test {
                assertEquals(persona.copy(widgets = listOf(WidgetType.NOTES, WidgetType.MOMENTS)), awaitSettled())
            }
        }

    @Test
    fun missingConfigIsFetched() =
        runTest {
            val config = FakeConfigRepository(initial = null).apply { remoteConfig = TestData.config }

            LinkedViewModel(config).uiState.test {
                assertEquals(persona, awaitSettled())
            }
            assertEquals(1, config.refreshCalls.count)
        }

    @Test
    fun loadingWhileTheConfigIsFetched() =
        runTest {
            val fake = FakeConfigRepository(initial = null).apply { remoteConfig = TestData.config }
            val gate = CompletableDeferred<Unit>()
            val gated =
                object : ConfigRepository by fake {
                    override suspend fun refresh(): Result<ConfigRefresh> {
                        gate.await()
                        return fake.refresh()
                    }
                }
            val viewModel = LinkedViewModel(gated)

            viewModel.uiState.test {
                assertEquals(LinkedUiState.Loading, awaitItem())
                gate.complete(Unit)
                assertEquals(persona, awaitItem())
            }
        }

    @Test
    fun configCachedElsewhereReplacesTheError() =
        runTest {
            val config = FakeConfigRepository(initial = null).apply { refreshFailure = AppError.Network() }
            val viewModel = LinkedViewModel(config)

            viewModel.uiState.test {
                assertEquals(LinkedUiState.Error, awaitSettled())
                // `:app` refreshed the config in the meantime: the cache fills and the screen follows.
                config.configFlow.value = TestData.config
                assertEquals(persona, awaitItem())
            }
        }

    @Test
    fun failedFetchShowsErrorAndRetryRecovers() =
        runTest {
            val config = FakeConfigRepository(initial = null).apply { refreshFailure = AppError.Network() }
            val viewModel = LinkedViewModel(config)

            viewModel.uiState.test {
                assertEquals(LinkedUiState.Error, awaitSettled())

                config.refreshFailure = null
                config.remoteConfig = TestData.config
                viewModel.onEvent(LinkedEvent.Retry)

                assertEquals(persona, awaitSettled())
            }
            assertEquals(2, config.refreshCalls.count)
        }

    /** The initial `Loading` may or may not be observed before the derived state; skips it. */
    private suspend fun ReceiveTurbine<LinkedUiState>.awaitSettled(): LinkedUiState {
        var state = awaitItem()
        while (state == LinkedUiState.Loading) state = awaitItem()
        return state
    }
}
