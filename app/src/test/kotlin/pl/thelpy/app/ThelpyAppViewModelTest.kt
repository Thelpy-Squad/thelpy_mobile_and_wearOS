package pl.thelpy.app

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import pl.thelpy.app.navigation.TopLevelTab
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.model.WidgetType
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSessionRepository
import pl.thelpy.core.testing.fakes.repository.TestData

/** T-030: root decision via SessionRepository, bottom tabs via ConfigRepository. */
internal class ThelpyAppViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val session = FakeSessionRepository()
    private val config = FakeConfigRepository()

    private fun viewModel() = ThelpyAppViewModel(session, config)

    @Test
    fun noSessionMeansOnboarding() =
        runTest {
            viewModel().uiState.test {
                assertEquals(AppUiState.Content(AppSession.SIGNED_OUT, listOf(TopLevelTab.TODAY)), awaitItem())
            }
        }

    @Test
    fun sessionMeansMainWithTabsFromConfig() =
        runTest {
            session.stateFlow.value = SessionState.Linked("patient-27", "P-27")
            config.configFlow.value = TestData.config.copy(widgets = WidgetType.entries.toSet())

            viewModel().uiState.test {
                assertEquals(
                    AppUiState.Content(
                        AppSession.LINKED,
                        listOf(TopLevelTab.TODAY, TopLevelTab.NOTES, TopLevelTab.THERAPY),
                    ),
                    awaitItem(),
                )
            }
        }

    @Test
    fun configWithoutHomeworkHidesTherapy() =
        runTest {
            session.stateFlow.value = SessionState.Linked("patient-27", "P-27")
            config.configFlow.value = TestData.config.copy(widgets = WidgetType.entries.toSet())

            viewModel().uiState.test {
                assertEquals(3, (awaitItem() as AppUiState.Content).tabs.size)
                config.configFlow.value = TestData.config.copy(widgets = setOf(WidgetType.NOTES, WidgetType.UNKNOWN))
                assertEquals(listOf(TopLevelTab.TODAY, TopLevelTab.NOTES), (awaitItem() as AppUiState.Content).tabs)
            }
        }

    @Test
    fun expiredSessionIsReported() =
        runTest {
            viewModel().uiState.test {
                assertEquals(AppSession.SIGNED_OUT, (awaitItem() as AppUiState.Content).session)
                session.expire()
                assertEquals(AppSession.EXPIRED, (awaitItem() as AppUiState.Content).session)
            }
        }

    @Test
    fun configIsRefreshedEachTimeThePhoneBecomesLinked() =
        runTest {
            viewModel()
            assertEquals(0, config.refreshCalls.count)

            session.link("K7M4QX")
            assertEquals(1, config.refreshCalls.count)

            session.signOut()
            session.link("K7M4QX")
            assertEquals(2, config.refreshCalls.count)
        }
}
