package pl.thelpy.wear.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.wear.service.CollectionController
import pl.thelpy.wear.service.CollectionSettings

/** W-011: after the system dialogs the collection starts, or a calm denial state stays until settings fix it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class) // Build.VERSION.SDK_INT = 36 (robolectric.properties): notifications are asked.
internal class PermissionsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = CollectionSettings(InMemoryPreferences())
    private val permissions = FakeSensingPermissions(missing = listOf(ACTIVITY))
    private val starter = FakeServiceStarter()
    private val viewModel by lazy {
        PermissionsViewModel(permissions, CollectionController(settings, permissions, starter))
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.effects(): MutableList<PermissionsEffect> {
        val effects = mutableListOf<PermissionsEffect>()
        backgroundScope.launch { viewModel.effects.collect { effects += it } }
        return effects
    }

    @Test
    fun explainsEveryGroupInAskingOrder() {
        assertEquals(
            PermissionsUiState.Explain(listOf(PermissionGroup.ACTIVITY, PermissionGroup.NOTIFICATIONS)),
            viewModel.state.value,
        )
    }

    @Test
    fun grantedAfterTheDialogsStartsTheCollectionAndCloses() =
        runTest(dispatcher) {
            settings.setEnabled(true)
            val effects = effects()
            permissions.missing = emptyList()

            viewModel.onEvent(PermissionsEvent.AllAsked)
            runCurrent()

            assertTrue(starter.running)
            assertEquals(listOf(PermissionsEffect.Done), effects)
        }

    @Test
    fun deniedShowsTheDenialUntilTheSettingsGrantIt() =
        runTest(dispatcher) {
            settings.setEnabled(true)
            val effects = effects()

            viewModel.onEvent(PermissionsEvent.AllAsked)
            runCurrent()
            assertEquals(PermissionsUiState.Denied, viewModel.state.value)
            assertFalse(starter.running)

            viewModel.onEvent(PermissionsEvent.Resumed)
            runCurrent()
            assertEquals(PermissionsUiState.Denied, viewModel.state.value)

            permissions.missing = emptyList()
            viewModel.onEvent(PermissionsEvent.Resumed)
            runCurrent()
            assertTrue(starter.running)
            assertEquals(listOf(PermissionsEffect.Done), effects)
        }

    @Test
    fun openingAgainStartsFromTheExplanation() =
        runTest(dispatcher) {
            viewModel.onEvent(PermissionsEvent.AllAsked)
            runCurrent()
            assertEquals(PermissionsUiState.Denied, viewModel.state.value)

            viewModel.onEvent(PermissionsEvent.Opened)

            assertEquals(
                PermissionsUiState.Explain(listOf(PermissionGroup.ACTIVITY, PermissionGroup.NOTIFICATIONS)),
                viewModel.state.value,
            )
            assertFalse(starter.running)
        }

    private companion object {
        const val ACTIVITY = "android.permission.ACTIVITY_RECOGNITION"
    }
}
