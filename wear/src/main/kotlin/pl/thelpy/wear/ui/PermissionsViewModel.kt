package pl.thelpy.wear.ui

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import pl.thelpy.wear.service.CollectionController
import pl.thelpy.wear.service.CollectionState
import pl.thelpy.wear.service.SensingPermissions
import javax.inject.Inject

/**
 * Permissions screen (W-011): explains each group ([PermissionPlan]), the route then asks the system dialogs in
 * order; afterwards the collection starts if the required permissions were granted
 * ([CollectionController.restore]), otherwise a calm denial state links to the app settings. Coming back from the
 * settings with the permission granted finishes the screen too.
 */
@HiltViewModel
internal class PermissionsViewModel
    @Inject
    constructor(
        private val permissions: SensingPermissions,
        private val controller: CollectionController,
    ) : ViewModel() {
        /** The system requests, in asking order. */
        val steps: List<PermissionStep> =
            PermissionPlan.steps(PermissionPlan.screenPermissions(permissions.requested, Build.VERSION.SDK_INT))

        private val mutableState =
            MutableStateFlow<PermissionsUiState>(PermissionsUiState.Explain(steps.map { it.group }))
        val state: StateFlow<PermissionsUiState> = mutableState.asStateFlow()

        private val effectChannel = Channel<PermissionsEffect>(Channel.BUFFERED)
        val effects: Flow<PermissionsEffect> = effectChannel.receiveAsFlow()

        fun onEvent(event: PermissionsEvent) {
            when (event) {
                PermissionsEvent.AllAsked -> {
                    viewModelScope.launch { finish() }
                }

                PermissionsEvent.Resumed -> {
                    if (mutableState.value is PermissionsUiState.Denied && permissions.missingRequired().isEmpty()) {
                        viewModelScope.launch { finish() }
                    }
                }

                PermissionsEvent.Opened -> {
                    mutableState.value = PermissionsUiState.Explain(steps.map { it.group })
                }
            }
        }

        private suspend fun finish() {
            if (permissions.missingRequired().isNotEmpty()) {
                mutableState.value = PermissionsUiState.Denied
                return
            }
            // The toggle is on when this screen opens from it; restore starts the service (STOPPED if it is off).
            if (controller.restore() == CollectionState.NEEDS_PERMISSIONS) {
                mutableState.value = PermissionsUiState.Denied
            } else {
                leave()
            }
        }

        @Suppress("RedundantSuspendModifier") // False positive: Channel.send suspends.
        private suspend fun leave() {
            effectChannel.send(PermissionsEffect.Done)
        }
    }

internal sealed interface PermissionsUiState {
    /** Before the system dialogs: one short explanation per group. */
    data class Explain(
        val groups: List<PermissionGroup>,
    ) : PermissionsUiState

    /** A required permission is still missing after asking: explain calmly, link to the app settings. */
    data object Denied : PermissionsUiState
}

internal sealed interface PermissionsEvent {
    /** The route has shown every system dialog that was still needed. */
    data object AllAsked : PermissionsEvent

    /** The screen is visible again (for example back from the app settings). */
    data object Resumed : PermissionsEvent

    /** The screen was opened: start from the explanation again. */
    data object Opened : PermissionsEvent
}

internal sealed interface PermissionsEffect {
    /** Back to the status screen. */
    data object Done : PermissionsEffect
}
