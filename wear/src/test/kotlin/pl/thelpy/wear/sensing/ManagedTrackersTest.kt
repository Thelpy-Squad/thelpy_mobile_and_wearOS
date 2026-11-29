package pl.thelpy.wear.sensing

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.testing.jvm.TestClock
import java.time.Duration
import kotlin.coroutines.EmptyCoroutineContext

/**
 * W-010 tracker management against a fake platform backend (virtual time + test clock): capability check, readings,
 * watchdog restarts and give-up, SDK errors, lost and failed connections, stop.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ManagedTrackersTest {
    private val clock = TestClock()
    private val backend = FakeTrackerBackend()
    private val trackers = ManagedTrackers(backend, clock, EmptyCoroutineContext)
    private val received = mutableListOf<SensorReading>()

    private fun TestScope.collect(): Job =
        backgroundScope.launch { trackers.readings().toList(received) }.also { runCurrent() }

    /** Moves the test clock and virtual time together, one second at a time. */
    private fun TestScope.pass(duration: Duration) {
        repeat(duration.seconds.toInt()) {
            clock.advanceBy(Duration.ofSeconds(1))
            advanceTimeBy(1_000)
            runCurrent()
        }
    }

    private fun hr(seconds: Long = 0): HrReading =
        HrReading(clock.instant().plusSeconds(seconds), ibiMs = listOf(800), ibiStatus = listOf(0))

    @Test
    fun startsTheSupportedTrackersAndForwardsTheirReadings() =
        runTest {
            backend.supported = setOf(TrackerKind.HEART_RATE, TrackerKind.ACCELEROMETER)
            collect()

            assertEquals(listOf(TrackerKind.HEART_RATE, TrackerKind.ACCELEROMETER), backend.starts)
            assertEquals(
                allTrackers(TrackerHealth.Unsupported) +
                    mapOf(
                        TrackerKind.HEART_RATE to TrackerHealth.Running,
                        TrackerKind.ACCELEROMETER to TrackerHealth.Running,
                    ),
                trackers.health.value,
            )

            val reading = hr()
            backend.deliver(TrackerKind.HEART_RATE, listOf(reading))
            runCurrent()

            assertEquals(listOf<SensorReading>(reading), received)
        }

    @Test
    fun stoppingTheCollectionStopsTheTrackersAndDisconnects() =
        runTest {
            val job = collect()

            job.cancel()
            runCurrent()

            assertEquals(TrackerKind.entries, backend.stops)
            assertEquals(1, backend.disconnects)
            assertEquals(allTrackers(TrackerHealth.Off), trackers.health.value)
        }

    @Test
    fun aQuietTrackerIsRestartedAfterTwoMinutesThenReportedAfterThreeRestarts() =
        runTest {
            // Only the three original trackers: the others would be quiet too and restarted as well.
            backend.supported = setOf(TrackerKind.HEART_RATE, TrackerKind.EDA, TrackerKind.ACCELEROMETER)
            collect()

            // Heart rate and EDA keep delivering; the accelerometer goes quiet from the start.
            fun feedOthers() {
                backend.deliver(TrackerKind.HEART_RATE, listOf(hr()))
                backend.deliver(TrackerKind.EDA, listOf(EdaReading(clock.instant(), value = 2f, status = 0)))
            }
            repeat(4) {
                pass(Duration.ofSeconds(30))
                feedOthers()
            }

            assertEquals(2, backend.starts.count { it == TrackerKind.ACCELEROMETER })
            assertEquals(listOf(TrackerKind.ACCELEROMETER), backend.stops)

            repeat(12) {
                pass(Duration.ofSeconds(30))
                feedOthers()
            }

            // Restarts at minutes 2, 4 and 6; at minute 8 the watchdog gives up.
            assertEquals(4, backend.starts.count { it == TrackerKind.ACCELEROMETER })
            assertEquals(1, backend.starts.count { it == TrackerKind.HEART_RATE })
            assertEquals(TrackerHealth.Failed(TrackerProblem.NO_DATA), trackers.health.value[TrackerKind.ACCELEROMETER])
            assertEquals(TrackerHealth.Running, trackers.health.value[TrackerKind.HEART_RATE])

            backend.deliver(TrackerKind.ACCELEROMETER, listOf(AccelReading(clock.instant(), 0f, 0f, 9.81f)))
            runCurrent()

            assertEquals(TrackerHealth.Running, trackers.health.value[TrackerKind.ACCELEROMETER])
        }

    @Test
    fun anSdkPolicyErrorIsShownAndNotRestarted() =
        runTest {
            collect()

            backend.fail(TrackerKind.EDA, TrackerProblem.DEVELOPER_MODE)
            runCurrent()
            pass(Duration.ofMinutes(10))

            assertEquals(TrackerHealth.Failed(TrackerProblem.DEVELOPER_MODE), trackers.health.value[TrackerKind.EDA])
            assertEquals(1, backend.starts.count { it == TrackerKind.EDA })
        }

    @Test
    fun anUnwatchedTrackerIsNotRestartedForBeingQuietButAWatchedOneIs() =
        runTest {
            val quiet = ManagedTrackers(backend, clock, EmptyCoroutineContext, unwatched = setOf(TrackerKind.LIGHT))
            backend.supported = setOf(TrackerKind.LIGHT, TrackerKind.EDA)
            backgroundScope.launch { quiet.readings().toList(received) }
            runCurrent()

            // Nothing arrives for two minutes: the watched EDA is restarted at the two-minute timeout, LIGHT is not.
            repeat(4) { pass(Duration.ofSeconds(30)) }

            assertEquals(1, backend.starts.count { it == TrackerKind.LIGHT })
            assertEquals(TrackerHealth.Running, quiet.health.value[TrackerKind.LIGHT])
            assertEquals(2, backend.starts.count { it == TrackerKind.EDA })
        }

    @Test
    fun aFailedConnectionIsRetriedAfterAMinute() =
        runTest {
            backend.connection = BackendConnection.Failed(TrackerProblem.SERVICE_UNAVAILABLE)
            collect()

            assertEquals(allTrackers(TrackerHealth.Failed(TrackerProblem.SERVICE_UNAVAILABLE)), trackers.health.value)
            assertEquals(emptyList<TrackerKind>(), backend.starts)

            backend.connection = null
            pass(Duration.ofMinutes(1))

            assertEquals(2, backend.connects)
            assertEquals(allTrackers(TrackerHealth.Running), trackers.health.value)
        }

    @Test
    fun aLostConnectionStopsTheTrackersAndReconnects() =
        runTest {
            collect()

            backend.loseConnection()
            runCurrent()

            assertEquals(allTrackers(TrackerHealth.Failed(TrackerProblem.SERVICE_UNAVAILABLE)), trackers.health.value)
            assertEquals(TrackerKind.entries, backend.stops)
            assertEquals(1, backend.disconnects)

            pass(Duration.ofMinutes(1))

            assertEquals(2, backend.connects)
            assertEquals(TrackerKind.entries + TrackerKind.entries, backend.starts)
        }
}

/** [TrackerBackend] that records calls; [deliver], [fail] and [loseConnection] play the platform's callbacks. */
internal class FakeTrackerBackend : TrackerBackend {
    var supported: Set<TrackerKind> = TrackerKind.entries.toSet()

    /** Result of the next [connect]; `null` = connected with [supported]. */
    var connection: BackendConnection? = null
    var connects = 0
    var disconnects = 0
    val starts = mutableListOf<TrackerKind>()
    val stops = mutableListOf<TrackerKind>()
    private val listeners = mutableMapOf<TrackerKind, TrackerEvents>()
    private var onLost: (() -> Unit)? = null

    override suspend fun connect(onConnectionLost: () -> Unit): BackendConnection {
        connects++
        onLost = onConnectionLost
        return connection ?: BackendConnection.Connected(supported)
    }

    override fun start(
        kind: TrackerKind,
        events: TrackerEvents,
    ) {
        starts += kind
        listeners[kind] = events
    }

    override fun stop(kind: TrackerKind) {
        stops += kind
        listeners.remove(kind)
    }

    override fun disconnect() {
        disconnects++
    }

    fun deliver(
        kind: TrackerKind,
        readings: List<SensorReading>,
    ) {
        listeners[kind]?.onReadings(readings)
    }

    fun fail(
        kind: TrackerKind,
        problem: TrackerProblem,
    ) {
        listeners[kind]?.onError(problem)
    }

    fun loseConnection() {
        onLost?.invoke()
    }
}
