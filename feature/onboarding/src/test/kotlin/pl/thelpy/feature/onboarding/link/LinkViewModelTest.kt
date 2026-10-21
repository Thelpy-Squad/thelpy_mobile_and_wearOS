package pl.thelpy.feature.onboarding.link

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.LinkedPatient
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeSessionRepository

/** T-031: P03 link success / invalid / expired / network error, input handling and the loading state. */
internal class LinkViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val session = FakeSessionRepository()

    private fun viewModel(
        repository: SessionRepository = session,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) = LinkViewModel(repository, savedStateHandle)

    @Test
    fun startsEmpty() =
        runTest {
            viewModel().uiState.test {
                val state = awaitItem()
                assertEquals(LinkUiState.Editing(code = ""), state)
                assertFalse(state.canSubmit)
            }
        }

    @Test
    fun codeIsSanitizedAndSubmitNeedsSixCharacters() =
        runTest {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(LinkEvent.CodeChanged("k7m-4q"))
                val partial = awaitItem()
                assertEquals("K7M4Q", partial.code)
                assertFalse(partial.canSubmit)

                viewModel.onEvent(LinkEvent.CodeChanged("k7m-4qx-extra"))
                val full = awaitItem()
                assertEquals("K7M4QX", full.code)
                assertTrue(full.canSubmit)
            }
        }

    @Test
    fun submitWithIncompleteCodeDoesNothing() =
        runTest {
            val viewModel = viewModel()
            viewModel.onEvent(LinkEvent.CodeChanged("K7M"))

            viewModel.onEvent(LinkEvent.Submit)

            assertEquals(0, session.linkCalls.count)
        }

    @Test
    fun validCodeLinksAndEmitsLinked() =
        runTest {
            val viewModel = viewModel()
            viewModel.onEvent(LinkEvent.CodeChanged("K7M4QX"))

            viewModel.effects.test {
                viewModel.onEvent(LinkEvent.Submit)
                assertEquals(LinkEffect.Linked, awaitItem())
            }
            assertEquals(listOf("K7M4QX"), session.linkCalls.calls)
            assertEquals(SessionState.Linked("patient-27", "P-27"), session.stateFlow.value)
        }

    @Test
    fun invalidCodeShowsInvalidError() =
        runTest {
            assertErrorAfterSubmit(code = "ABC123", expected = LinkError.InvalidCode)
        }

    @Test
    fun expiredCodeShowsExpiredError() =
        runTest {
            assertErrorAfterSubmit(code = "EXP123", expected = LinkError.ExpiredCode)
        }

    @Test
    fun networkFailureShowsConnectionError() =
        runTest {
            session.linkFailure = AppError.Network()
            assertErrorAfterSubmit(code = "K7M4QX", expected = LinkError.Connection)
        }

    @Test
    fun serverFailureShowsConnectionError() =
        runTest {
            session.linkFailure = AppError.Server(status = 500)
            assertErrorAfterSubmit(code = "K7M4QX", expected = LinkError.Connection)
        }

    @Test
    fun rateLimitShowsRateLimitedError() =
        runTest {
            session.linkFailure = AppError.Server(status = 429, code = "RATE_LIMITED")
            assertErrorAfterSubmit(code = "K7M4QX", expected = LinkError.RateLimited)
        }

    @Test
    fun editingTheCodeClearsTheError() =
        runTest {
            val viewModel = viewModel()
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(LinkEvent.CodeChanged("ABC123"))
                awaitItem()
                viewModel.onEvent(LinkEvent.Submit)
                assertEquals(LinkUiState.Editing("ABC123", LinkError.InvalidCode), awaitSettled())
                viewModel.onEvent(LinkEvent.CodeChanged("ABC12"))
                assertEquals(LinkUiState.Editing("ABC12"), awaitItem())
            }
        }

    @Test
    fun retryAfterConnectionErrorLinks() =
        runTest {
            session.linkFailure = AppError.Network()
            val viewModel = viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            viewModel.onEvent(LinkEvent.CodeChanged("K7M4QX"))
            viewModel.onEvent(LinkEvent.Submit)
            assertEquals(LinkUiState.Editing("K7M4QX", LinkError.Connection), viewModel.uiState.value)
            assertTrue(viewModel.uiState.value.canSubmit)

            session.linkFailure = null
            viewModel.effects.test {
                viewModel.onEvent(LinkEvent.Submit)
                assertEquals(LinkEffect.Linked, awaitItem())
            }
            assertEquals(2, session.linkCalls.count)
        }

    @Test
    fun linkingIsLoadingAndIgnoresInputAndRepeatedSubmits() =
        runTest {
            val gated = GatedSessionRepository(session)
            val viewModel = viewModel(repository = gated)

            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(LinkEvent.CodeChanged("K7M4QX"))
                assertEquals(LinkUiState.Editing("K7M4QX"), awaitItem())
                viewModel.onEvent(LinkEvent.Submit)
                val loading = awaitItem()
                assertEquals(LinkUiState.Linking("K7M4QX"), loading)
                assertFalse(loading.canSubmit)

                viewModel.onEvent(LinkEvent.Submit)
                viewModel.onEvent(LinkEvent.CodeChanged("ABC"))
                expectNoEvents()

                gated.gate.complete(Unit)
                // Success keeps the loading state: the screen navigates away.
                expectNoEvents()
            }
            assertEquals(1, session.linkCalls.count)
        }

    /** T-080: a code read from a QR on P04 fills the field and links at once, through the same repository call. */
    @Test
    fun scannedCodeLinksLikeATypedOne() =
        runTest {
            val handle = SavedStateHandle()
            val viewModel = viewModel(savedStateHandle = handle)

            viewModel.effects.test {
                viewModel.onEvent(LinkEvent.CodeScanned("k7m4qx"))
                assertEquals(LinkEffect.Linked, awaitItem())
            }
            assertEquals(listOf("K7M4QX"), session.linkCalls.calls)
            assertEquals("K7M4QX", handle.get<String>("code"))
        }

    @Test
    fun scannedInvalidCodeIsExplainedOnTheField() =
        runTest {
            val viewModel = viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

            viewModel.onEvent(LinkEvent.CodeScanned("ABC123"))

            assertEquals(LinkUiState.Editing("ABC123", LinkError.InvalidCode), viewModel.uiState.value)
        }

    @Test
    fun scannedCodeIsIgnoredWhileLinking() =
        runTest {
            val gated = GatedSessionRepository(session)
            val viewModel = viewModel(repository = gated)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            viewModel.onEvent(LinkEvent.CodeChanged("K7M4QX"))
            viewModel.onEvent(LinkEvent.Submit)

            viewModel.onEvent(LinkEvent.CodeScanned("ABC123"))

            assertEquals(LinkUiState.Linking("K7M4QX"), viewModel.uiState.value)
            gated.gate.complete(Unit)
            assertEquals(listOf("K7M4QX"), session.linkCalls.calls)
        }

    @Test
    fun codeSurvivesProcessDeath() =
        runTest {
            val handle = SavedStateHandle()
            viewModel(savedStateHandle = handle).onEvent(LinkEvent.CodeChanged("K7M4QX"))

            assertEquals("K7M4QX", viewModel(savedStateHandle = handle).uiState.value.code)
        }

    @Test
    fun mapsErrors() {
        assertEquals(LinkError.InvalidCode, AppError.InvalidCode().toLinkError())
        assertEquals(LinkError.ExpiredCode, AppError.ExpiredCode().toLinkError())
        assertEquals(LinkError.RateLimited, AppError.Server(status = 429).toLinkError())
        assertEquals(LinkError.Connection, AppError.Unauthorized().toLinkError())
        assertEquals(LinkError.Connection, AppError.Unknown().toLinkError())
        assertEquals(LinkError.Connection, IllegalStateException().toLinkError())
    }

    private suspend fun assertErrorAfterSubmit(
        code: String,
        expected: LinkError,
    ) {
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitItem()
            viewModel.onEvent(LinkEvent.CodeChanged(code))
            assertEquals(LinkUiState.Editing(code), awaitItem())
            viewModel.onEvent(LinkEvent.Submit)
            val state = awaitSettled()
            assertEquals(LinkUiState.Editing(code, expected), state)
            assertTrue("retry stays possible", state.canSubmit)
        }
        assertEquals(SessionState.SignedOut, session.stateFlow.value)
    }

    /** T-045: `LinkRoute(sessionExpired = true)` keeps its explanation while typing, linking and after an error. */
    @Test
    fun sessionExpiredArgumentIsKeptThroughTheWholeScreen() =
        runTest {
            assertFalse(viewModel().uiState.value.sessionExpired)

            val viewModel = viewModel(savedStateHandle = SavedStateHandle(mapOf("sessionExpired" to true)))
            viewModel.uiState.test {
                assertEquals(LinkUiState.Editing(code = "", sessionExpired = true), awaitItem())
                viewModel.onEvent(LinkEvent.CodeChanged("EXP123"))
                assertTrue(awaitItem().sessionExpired)
                viewModel.onEvent(LinkEvent.Submit)
                assertEquals(
                    LinkUiState.Editing("EXP123", LinkError.ExpiredCode, sessionExpired = true),
                    awaitSettled(),
                )
            }
            viewModel.effects.test {
                viewModel.onEvent(LinkEvent.CodeChanged("K7M4QX"))
                viewModel.onEvent(LinkEvent.Submit)
                assertEquals(LinkEffect.Linked, awaitItem())
            }
            assertTrue(viewModel.uiState.value.sessionExpired)
        }

    /** The loading state may or may not be observed (the fake answers at once); skips it. */
    private suspend fun ReceiveTurbine<LinkUiState>.awaitSettled(): LinkUiState {
        var state = awaitItem()
        while (state is LinkUiState.Linking) state = awaitItem()
        return state
    }

    /** Holds [link] until [gate] completes, to observe the loading state. */
    private class GatedSessionRepository(
        private val delegate: FakeSessionRepository,
    ) : SessionRepository by delegate {
        val gate = CompletableDeferred<Unit>()

        override suspend fun link(code: String): Result<LinkedPatient> {
            gate.await()
            return delegate.link(code)
        }
    }
}
