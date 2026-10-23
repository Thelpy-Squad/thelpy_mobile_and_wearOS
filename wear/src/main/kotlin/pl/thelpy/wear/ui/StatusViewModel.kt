package pl.thelpy.wear.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.thelpy.core.common.WARSAW_ZONE
import pl.thelpy.wear.link.FlushTrigger
import pl.thelpy.wear.link.PhoneLink
import pl.thelpy.wear.link.PhonePresence
import pl.thelpy.wear.moment.MarkMoment
import pl.thelpy.wear.moment.MarkMomentViewModel
import pl.thelpy.wear.outbox.BatchOutbox
import pl.thelpy.wear.sensing.SensorTrackers
import pl.thelpy.wear.sensing.TrackerHealth
import pl.thelpy.wear.sensing.TrackerProblem
import pl.thelpy.wear.service.CollectionController
import pl.thelpy.wear.service.CollectionSettings
import pl.thelpy.wear.service.CollectionState
import pl.thelpy.wear.service.DeleteWatchData
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Optional
import javax.inject.Inject

/**
 * Status screen (W-011): the "Zbieraj dane" toggle ([CollectionController]), the status lines (measurement from the
 * trackers' health, nearby phone, last send in Europe/Warsaw, pending count), tracker problems, "Oznacz moment"
 * ([MarkMoment]) and "Usuń dane z zegarka" ([DeleteWatchData]). Opening the screen ([StatusEvent.Opened]) restores
 * the collection and flushes ([FlushTrigger.SCREEN_OPENED]). Debug builds add [DebugTools]. No stress information.
 */
@Suppress("LongParameterList") // One dependency per status line or action.
@HiltViewModel
internal class StatusViewModel
    @Inject
    constructor(
        private val controller: CollectionController,
        settings: CollectionSettings,
        outbox: BatchOutbox,
        private val link: PhoneLink,
        trackers: SensorTrackers,
        private val phone: PhonePresence,
        private val markMoment: MarkMoment,
        private val deleteWatchData: DeleteWatchData,
        debugTools: Optional<DebugTools>,
    ) : ViewModel() {
        private val debug: DebugTools? = debugTools.orElse(null)
        private val local = MutableStateFlow(LocalState())

        private val effectChannel = Channel<StatusEffect>(Channel.BUFFERED)
        val effects: Flow<StatusEffect> = effectChannel.receiveAsFlow()

        private val phoneNearby: Flow<Boolean> =
            flow {
                while (true) {
                    emit(phone.isPhoneNearby())
                    delay(PHONE_CHECK_INTERVAL.toMillis())
                }
            }

        private val linkLines: Flow<LinkLines> =
            combine(phoneNearby, link.lastSentAt, outbox.observeStatus()) { nearby, lastSent, status ->
                LinkLines(
                    phoneConnected = nearby,
                    lastSent = lastSent?.let(::formatTime),
                    pending = status.pendingBatches + status.pendingMarks,
                )
            }

        private val collectionLines: Flow<CollectionLines> =
            combine(settings.enabled, trackers.health) { enabled, health ->
                CollectionLines(
                    enabled = enabled,
                    measuring = health.values.any { it == TrackerHealth.Running },
                    problems =
                        health.values
                            .filterIsInstance<TrackerHealth.Failed>()
                            .map { it.problem }
                            .distinct(),
                )
            }

        val state: StateFlow<StatusUiState> =
            combine(
                collectionLines,
                linkLines,
                debug?.observe() ?: flowOf(null),
                local,
            ) { collection, link, debugInfo, local ->
                StatusUiState.Content(
                    collecting = collection.enabled,
                    measuring = collection.measuring,
                    phoneConnected = link.phoneConnected,
                    lastSent = link.lastSent,
                    pending = link.pending,
                    trackerProblems = collection.problems,
                    needsPermissions = collection.enabled && local.needsPermissions,
                    debug = debugInfo,
                    confirmDelete = local.confirmDelete,
                    momentSaved = local.momentSaved,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), StatusUiState.Loading)

        fun onEvent(event: StatusEvent) {
            when (event) {
                StatusEvent.Opened -> {
                    viewModelScope.launch { opened() }
                }

                is StatusEvent.SetCollecting -> {
                    viewModelScope.launch { setCollecting(event.enabled) }
                }

                StatusEvent.GrantPermissions -> {
                    viewModelScope.launch {
                        effectChannel.send(
                            StatusEffect.OpenPermissions,
                        )
                    }
                }

                StatusEvent.MarkMoment -> {
                    mark()
                }

                StatusEvent.RequestDelete -> {
                    local.update { it.copy(confirmDelete = true) }
                }

                StatusEvent.DismissDelete -> {
                    local.update { it.copy(confirmDelete = false) }
                }

                StatusEvent.ConfirmDelete -> {
                    viewModelScope.launch { delete() }
                }

                is StatusEvent.SetSendInterval -> {
                    setSendInterval(event.minutes)
                }
            }
        }

        private suspend fun opened() {
            val result = controller.restore()
            local.update { it.copy(needsPermissions = result.needsPermissions()) }
            link.requestFlush(FlushTrigger.SCREEN_OPENED)
        }

        private suspend fun setCollecting(enabled: Boolean) {
            val result = controller.setEnabled(enabled)
            local.update { it.copy(needsPermissions = result.needsPermissions()) }
            if (result == CollectionState.NEEDS_PERMISSIONS) effectChannel.send(StatusEffect.OpenPermissions)
        }

        private fun mark() {
            if (local.value.marking) return
            local.update { it.copy(marking = true) }
            viewModelScope.launch {
                try {
                    // Sent or queued: the mark is stored on the watch either way, so it is always confirmed.
                    markMoment()
                    local.update { it.copy(momentSaved = true) }
                    delay(MarkMomentViewModel.CONFIRMATION_MILLIS)
                } finally {
                    local.update { it.copy(marking = false, momentSaved = false) }
                }
            }
        }

        private fun setSendInterval(minutes: Long) {
            val tools = debug ?: return
            viewModelScope.launch { tools.setSendIntervalMinutes(minutes) }
        }

        private suspend fun delete() {
            deleteWatchData()
            local.update { it.copy(confirmDelete = false) }
        }

        private fun CollectionState.needsPermissions(): Boolean = this == CollectionState.NEEDS_PERMISSIONS

        private data class LocalState(
            val needsPermissions: Boolean = false,
            val confirmDelete: Boolean = false,
            val marking: Boolean = false,
            val momentSaved: Boolean = false,
        )

        private data class LinkLines(
            val phoneConnected: Boolean,
            val lastSent: String?,
            val pending: Int,
        )

        private data class CollectionLines(
            val enabled: Boolean,
            val measuring: Boolean,
            val problems: List<TrackerProblem>,
        )

        companion object {
            /** How often "Telefon: połączony/brak" is checked while the screen is visible (one capability query). */
            val PHONE_CHECK_INTERVAL: Duration = Duration.ofSeconds(30)

            private const val STOP_TIMEOUT_MILLIS = 5_000L
            private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

            /** "HH:mm" in Europe/Warsaw (the instant comes from the injected clock through [PhoneLink]). */
            fun formatTime(instant: Instant): String = TIME.format(instant.atZone(WARSAW_ZONE))
        }
    }

internal sealed interface StatusUiState {
    data object Loading : StatusUiState

    data class Content(
        /** The "Zbieraj dane" toggle. */
        val collecting: Boolean,
        /** "Pomiar: włączony" — a tracker is running. */
        val measuring: Boolean,
        /** "Telefon: połączony" — a nearby phone runs Thelpy. */
        val phoneConnected: Boolean,
        /** "Ostatnia wysyłka" as HH:mm (Europe/Warsaw), `null` = "—" (nothing sent yet, or the data was deleted). */
        val lastSent: String?,
        /** "Czeka na wysłanie": batches and marks in the outbox. */
        val pending: Int,
        /** Calm status lines of trackers that do not work (for example developer mode). */
        val trackerProblems: List<TrackerProblem> = emptyList(),
        /** The toggle is on but a required permission is missing. */
        val needsPermissions: Boolean = false,
        /** Debug builds only. */
        val debug: DebugInfo? = null,
        /** The "Usuń dane z zegarka" confirmation is open. */
        val confirmDelete: Boolean = false,
        /** "Zapisano moment" is shown. */
        val momentSaved: Boolean = false,
    ) : StatusUiState
}

internal sealed interface StatusEvent {
    /** The app or its status screen became visible. */
    data object Opened : StatusEvent

    data class SetCollecting(
        val enabled: Boolean,
    ) : StatusEvent

    data object GrantPermissions : StatusEvent

    data object MarkMoment : StatusEvent

    data object RequestDelete : StatusEvent

    data object DismissDelete : StatusEvent

    data object ConfirmDelete : StatusEvent

    /** Debug builds only: the send-interval override. */
    data class SetSendInterval(
        val minutes: Long,
    ) : StatusEvent
}

internal sealed interface StatusEffect {
    /** The toggle needs permissions: show the permissions screen. */
    data object OpenPermissions : StatusEffect
}
