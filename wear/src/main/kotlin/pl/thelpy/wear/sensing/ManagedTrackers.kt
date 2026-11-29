package pl.thelpy.wear.sensing

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import kotlin.coroutines.CoroutineContext

/**
 * [SensorTrackers] over a platform [TrackerBackend] (W-010): connect, check the capability list, start the supported
 * trackers, watch each one with a [TrackerWatchdog] (checked every [checkEvery]), and stop everything when the
 * collection is cancelled. A lost or failed connection is retried after [reconnectAfter]; meanwhile the trackers
 * show [TrackerProblem.SERVICE_UNAVAILABLE]. A tracker error (permission, SDK policy) is final for that tracker until
 * the next collection: restarts would not fix it, so the watchdog leaves it alone.
 *
 * [unwatched] kinds get no watchdog at all: on-change sensors (light, step counter) may legitimately stay silent for
 * a long time, so a quiet one is not restarted (arousal test). Their errors are still reported.
 *
 * Backend calls run in [backendContext] (the main thread on the watch); events from the backend's callbacks are
 * queued and handled by one coroutine, so the watchdogs need no locking.
 */
internal class ManagedTrackers(
    private val backend: TrackerBackend,
    private val clock: Clock,
    private val backendContext: CoroutineContext,
    private val checkEvery: Duration = CHECK_INTERVAL,
    private val reconnectAfter: Duration = RECONNECT_DELAY,
    private val unwatched: Set<TrackerKind> = emptySet(),
) : SensorTrackers {
    private val state = MutableStateFlow(allTrackers(TrackerHealth.Off))

    override val health: StateFlow<Map<TrackerKind, TrackerHealth>> = state.asStateFlow()

    override fun readings(): Flow<SensorReading> =
        channelFlow {
            try {
                while (true) {
                    connectAndCollect()
                    delay(reconnectAfter.toMillis())
                }
            } finally {
                state.value = allTrackers(TrackerHealth.Off)
            }
        }.buffer(READINGS_BUFFER)

    /** One connection: returns when it fails or ends (with the trackers marked unavailable). */
    private suspend fun ProducerScope<SensorReading>.connectAndCollect() {
        val events = Channel<Event>(Channel.UNLIMITED)
        try {
            val connection = withContext(backendContext) { backend.connect { events.trySend(Event.ConnectionLost) } }
            when (connection) {
                is BackendConnection.Failed -> {
                    state.value = allTrackers(TrackerHealth.Failed(connection.problem))
                }

                is BackendConnection.Connected -> {
                    collectConnected(TrackerKind.entries.filter { it in connection.supported }, events)
                    state.value = allTrackers(TrackerHealth.Failed(TrackerProblem.SERVICE_UNAVAILABLE))
                }
            }
        } finally {
            withContext(NonCancellable + backendContext) { backend.disconnect() }
        }
    }

    /** Runs the [active] trackers until the connection is lost; stops them however it ends. */
    private suspend fun ProducerScope<SensorReading>.collectConnected(
        active: List<TrackerKind>,
        events: Channel<Event>,
    ) {
        state.value =
            TrackerKind.entries.associateWith { if (it in active) TrackerHealth.Running else TrackerHealth.Unsupported }
        try {
            withContext(backendContext) { active.forEach { backend.start(it, eventsOf(it, events)) } }
            val now = clock.instant()
            val watchdogs =
                active
                    .filter { it !in unwatched }
                    .associateWith { TrackerWatchdog().apply { onStarted(now) } }
            coroutineScope {
                val ticker =
                    launch {
                        while (true) {
                            delay(checkEvery.toMillis())
                            events.send(Event.Tick)
                        }
                    }
                handle(events, watchdogs)
                ticker.cancel()
            }
        } finally {
            withContext(NonCancellable + backendContext) { active.forEach(backend::stop) }
        }
    }

    /** Handles events until the connection is lost. */
    private suspend fun ProducerScope<SensorReading>.handle(
        events: Channel<Event>,
        watchdogs: Map<TrackerKind, TrackerWatchdog>,
    ) {
        val broken = mutableSetOf<TrackerKind>()
        for (event in events) {
            when (event) {
                is Event.Data -> {
                    watchdogs[event.kind]?.onData(clock.instant())
                    if (event.kind !in broken) setHealth(event.kind, TrackerHealth.Running)
                    event.readings.forEach { send(it) }
                }

                is Event.Error -> {
                    broken += event.kind
                    setHealth(event.kind, TrackerHealth.Failed(event.problem))
                }

                Event.Tick -> {
                    watchdogs.filterKeys { it !in broken }.forEach { (kind, dog) -> check(kind, dog, events) }
                }

                Event.ConnectionLost -> {
                    return
                }
            }
        }
    }

    @Suppress("RedundantSuspendModifier") // False positive: the restart switches to the backend's context.
    private suspend fun check(
        kind: TrackerKind,
        watchdog: TrackerWatchdog,
        events: Channel<Event>,
    ) {
        when (watchdog.check(clock.instant())) {
            TrackerWatchdog.Verdict.RESTART -> {
                withContext(backendContext) {
                    backend.stop(kind)
                    backend.start(kind, eventsOf(kind, events))
                }
            }

            TrackerWatchdog.Verdict.GIVE_UP -> {
                setHealth(kind, TrackerHealth.Failed(TrackerProblem.NO_DATA))
            }

            TrackerWatchdog.Verdict.OK, TrackerWatchdog.Verdict.FAILED -> {
                Unit
            }
        }
    }

    private fun setHealth(
        kind: TrackerKind,
        health: TrackerHealth,
    ) {
        state.update { if (it[kind] == health) it else it + (kind to health) }
    }

    private fun eventsOf(
        kind: TrackerKind,
        events: Channel<Event>,
    ): TrackerEvents =
        object : TrackerEvents {
            override fun onReadings(readings: List<SensorReading>) {
                events.trySend(Event.Data(kind, readings))
            }

            override fun onError(problem: TrackerProblem) {
                events.trySend(Event.Error(kind, problem))
            }
        }

    private sealed interface Event {
        data class Data(
            val kind: TrackerKind,
            val readings: List<SensorReading>,
        ) : Event

        data class Error(
            val kind: TrackerKind,
            val problem: TrackerProblem,
        ) : Event

        data object Tick : Event

        data object ConnectionLost : Event
    }

    companion object {
        /** How often the watchdogs are asked (well below their 2-minute timeout). */
        val CHECK_INTERVAL: Duration = Duration.ofSeconds(30)

        /** Wait before connecting again after a failed or lost connection. */
        val RECONNECT_DELAY: Duration = Duration.ofMinutes(1)

        /** Readings queued for the collector: a batch from the backend arrives as a burst of them (arousal test). */
        private const val READINGS_BUFFER = 256
    }
}
