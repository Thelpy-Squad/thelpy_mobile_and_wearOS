package pl.thelpy.feature.moments.settings

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.MomentDefaults
import pl.thelpy.core.testing.MainDispatcherRule
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import pl.thelpy.core.testing.fakes.repository.TestData
import pl.thelpy.feature.moments.settings.MomentSettingsUiState.Content
import java.time.LocalTime

class MomentSettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val settings = FakeSettingsRepository(AppSettings())
    private val config =
        FakeConfigRepository(
            TestData.config.copy(momentDefaults = MomentDefaults(2, LocalTime.of(23, 0), LocalTime.of(6, 0))),
        )
    private val viewModel by lazy { MomentSettingsViewModel(settings, config) }

    @Test
    fun withoutOverrides_showsTheTherapistDefaults() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                assertEquals(
                    Content(
                        dailyPromptLimit = 2,
                        onlyRecord = false,
                        quietHoursStart = LocalTime.of(23, 0),
                        quietHoursEnd = LocalTime.of(6, 0),
                        customized = false,
                    ),
                    awaitContent(),
                )
            }
        }

    @Test
    fun withoutConfig_showsTheSpecDefaults() =
        runTest(mainDispatcherRule.testDispatcher) {
            config.configFlow.value = null
            viewModel.uiState.test {
                val content = awaitContent()
                assertEquals(3, content.dailyPromptLimit)
                assertEquals(LocalTime.of(22, 0), content.quietHoursStart)
                assertEquals(LocalTime.of(7, 0), content.quietHoursEnd)
            }
        }

    @Test
    fun choices_areStoredAsOverrides() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(MomentSettingsEvent.PromptLimitSelected(5))
                viewModel.onEvent(MomentSettingsEvent.OnlyRecordChanged(true))
                assertTrue(awaitContentWhere { it.dailyPromptLimit == 5 && it.onlyRecord }.customized)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(5, settings.settingsFlow.value.momentPromptLimit)
            assertTrue(settings.settingsFlow.value.onlyRecordMode)
        }

    @Test
    fun anOutOfRangeLimitIsIgnored() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(MomentSettingsEvent.PromptLimitSelected(6))
                cancelAndIgnoreRemainingEvents()
            }
            assertNull(settings.settingsFlow.value.momentPromptLimit)
        }

    @Test
    fun quietHours_pickerEditsTheChosenBoundary() =
        runTest(mainDispatcherRule.testDispatcher) {
            viewModel.uiState.test {
                awaitContent()
                viewModel.onEvent(MomentSettingsEvent.EditQuietHours(QuietHoursBoundary.START))
                assertEquals(QuietHoursBoundary.START, awaitContentWhere { it.editing != null }.editing)

                viewModel.onEvent(MomentSettingsEvent.QuietHoursPicked(LocalTime.of(21, 30)))
                val picked = awaitContentWhere { it.quietHoursStart == LocalTime.of(21, 30) && it.editing == null }
                assertEquals(LocalTime.of(6, 0), picked.quietHoursEnd)

                viewModel.onEvent(MomentSettingsEvent.EditQuietHours(QuietHoursBoundary.END))
                awaitContentWhere { it.editing == QuietHoursBoundary.END }
                viewModel.onEvent(MomentSettingsEvent.TimePickerDismissed)
                assertNull(awaitContentWhere { it.editing == null }.editing)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(LocalTime.of(21, 30), settings.settingsFlow.value.quietHoursStart)
            assertNull(settings.settingsFlow.value.quietHoursEnd)
        }

    @Test
    fun reset_goesBackToTheTherapistDefaults() =
        runTest(mainDispatcherRule.testDispatcher) {
            settings.settingsFlow.value =
                AppSettings(momentPromptLimit = 0, quietHoursStart = LocalTime.of(20, 0), onlyRecordMode = true)
            viewModel.uiState.test {
                assertTrue(awaitContent().customized)
                viewModel.onEvent(MomentSettingsEvent.ResetToDefaults)
                val reset = awaitContentWhere { !it.customized }
                assertEquals(2, reset.dailyPromptLimit)
                assertFalse(reset.onlyRecord)
                assertEquals(LocalTime.of(23, 0), reset.quietHoursStart)
            }
            assertNull(settings.settingsFlow.value.momentPromptLimit)
        }

    private suspend fun ReceiveTurbine<MomentSettingsUiState>.awaitContent(): Content {
        var state = awaitItem()
        while (state !is Content) state = awaitItem()
        return state
    }

    private suspend fun ReceiveTurbine<MomentSettingsUiState>.awaitContentWhere(
        predicate: (Content) -> Boolean,
    ): Content {
        var state = awaitContent()
        while (!predicate(state)) state = awaitContent()
        return state
    }
}
