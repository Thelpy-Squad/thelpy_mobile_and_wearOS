package pl.thelpy.wear.sensing

import android.content.Context
import android.os.SystemClock
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.PpgType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import pl.thelpy.core.common.ArousalTestEnabled
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.resume

/**
 * [TrackerBackend] over the Samsung Health Sensor SDK 1.4.1 (W-010): `HealthTrackingService` + `ConnectionListener`,
 * the capability list (`getTrackingCapability()`), and one `HealthTracker` per kind (HEART_RATE_CONTINUOUS,
 * EDA_CONTINUOUS, ACCELEROMETER_CONTINUOUS; arousal test: PPG_CONTINUOUS, green only, when [arousalTest]) whose
 * `TrackerEventListener` is set and unset. Data points go through [SamsungDataPoints]. `SDK_POLICY_ERROR` (the Health
 * Sensor Service is not in developer mode) becomes [TrackerProblem.DEVELOPER_MODE]. Called on the main thread
 * ([ManagedTrackers]' backend context). Verified only by compilation on the JVM: WEAR_DEVICE_CHECKS has the on-watch
 * checks. Logs nothing; problems show in [SensorTrackers.health].
 *
 * With the screen off the SDK buffers heart rate and EDA and keeps only ~35 points (D-085): every accelerometer
 * delivery (~12 s, also in deep sleep) flushes the other trackers, at most once per
 * [TrackerFlushThrottle.FLUSH_INTERVAL].
 */
internal class SamsungTrackerBackend
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @ArousalTestEnabled private val arousalTest: Boolean,
    ) : TrackerBackend {
        private val appContext = context.applicationContext
        private var service: HealthTrackingService? = null
        private val trackers = ConcurrentHashMap<TrackerKind, HealthTracker>()
        private val flushThrottle = TrackerFlushThrottle()

        override suspend fun connect(onConnectionLost: () -> Unit): BackendConnection =
            suspendCancellableCoroutine { continuation ->
                var connected = false
                lateinit var created: HealthTrackingService
                val listener =
                    object : ConnectionListener {
                        override fun onConnectionSuccess() {
                            connected = true
                            val supported = supportedKinds(created)
                            if (continuation.isActive) continuation.resume(BackendConnection.Connected(supported))
                        }

                        override fun onConnectionEnded() {
                            if (continuation.isActive) {
                                continuation.resume(BackendConnection.Failed(TrackerProblem.SERVICE_UNAVAILABLE))
                            } else if (connected) {
                                onConnectionLost()
                            }
                        }

                        override fun onConnectionFailed(error: HealthTrackerException) {
                            if (continuation.isActive) {
                                continuation.resume(BackendConnection.Failed(TrackerProblem.SERVICE_UNAVAILABLE))
                            } else if (connected) {
                                onConnectionLost()
                            }
                        }
                    }
                created = HealthTrackingService(listener, appContext)
                service = created
                created.connectService()
            }

        override fun start(
            kind: TrackerKind,
            events: TrackerEvents,
        ) {
            val tracker =
                try {
                    trackers.getOrPut(kind) { checkNotNull(service).trackerOf(kind) }
                } catch (
                    @Suppress("SwallowedException") e: IllegalStateException,
                ) {
                    null
                } catch (
                    @Suppress("SwallowedException") e: IllegalArgumentException,
                ) {
                    null
                }
            if (tracker == null) {
                // Not connected any more, or the platform refuses this tracker type.
                events.onError(TrackerProblem.SERVICE_UNAVAILABLE)
                return
            }
            tracker.setEventListener(
                object : HealthTracker.TrackerEventListener {
                    override fun onDataReceived(points: List<DataPoint>) {
                        events.onReadings(SamsungDataPoints.readings(kind, points))
                        if (kind == TrackerKind.ACCELEROMETER) flushBuffered()
                    }

                    override fun onFlushCompleted() = Unit

                    override fun onError(error: HealthTracker.TrackerError) {
                        events.onError(error.toProblem())
                    }
                },
            )
        }

        override fun stop(kind: TrackerKind) {
            trackers[kind]?.unsetEventListener()
        }

        override fun disconnect() {
            trackers.clear()
            flushThrottle.reset()
            service?.disconnectService()
            service = null
        }

        /** Heart rate and EDA deliver what they buffered while the screen is off (D-085). */
        private fun flushBuffered() {
            if (!flushThrottle.shouldFlush(SystemClock.elapsedRealtime())) return
            trackers.forEach { (kind, tracker) ->
                if (kind != TrackerKind.ACCELEROMETER) {
                    try {
                        tracker.flush()
                    } catch (
                        @Suppress("SwallowedException") e: IllegalStateException,
                    ) {
                        // Disconnected meanwhile; the watchdog reconnects.
                    }
                }
            }
        }

        /** The SDK's tracker of [kind]; PPG has its own overload (green channel only, arousal test). */
        private fun HealthTrackingService.trackerOf(kind: TrackerKind): HealthTracker =
            if (kind == TrackerKind.PPG) {
                getHealthTracker(HealthTrackerType.PPG_CONTINUOUS, setOf(PpgType.GREEN))
            } else {
                getHealthTracker(checkNotNull(kind.sdkType()))
            }

        private fun supportedKinds(service: HealthTrackingService): Set<TrackerKind> {
            val types = service.trackingCapability.supportHealthTrackerTypes.toSet()
            return TrackerKind.entries
                .filter { kind ->
                    val type = kind.sdkType()
                    type != null && type in types && (kind != TrackerKind.PPG || arousalTest)
                }.toSet()
        }
    }

/**
 * The SDK's continuous tracker of each kind this backend owns (M9 brief §1; PPG_CONTINUOUS for the arousal test),
 * `null` for the kinds that come from the Android sensors.
 */
internal fun TrackerKind.sdkType(): HealthTrackerType? =
    when (this) {
        TrackerKind.HEART_RATE -> HealthTrackerType.HEART_RATE_CONTINUOUS

        TrackerKind.EDA -> HealthTrackerType.EDA_CONTINUOUS

        TrackerKind.ACCELEROMETER -> HealthTrackerType.ACCELEROMETER_CONTINUOUS

        TrackerKind.PPG -> HealthTrackerType.PPG_CONTINUOUS

        TrackerKind.ANDROID_ACCELEROMETER,
        TrackerKind.GYROSCOPE,
        TrackerKind.GRAVITY,
        TrackerKind.PRESSURE,
        TrackerKind.LIGHT,
        TrackerKind.STEP_COUNTER,
        TrackerKind.HEART_RATE_ANDROID,
        TrackerKind.PPG_RAW,
        -> null
    }

/** SDK_POLICY_ERROR: the Health Sensor Service runs without developer mode and refuses this (unlisted) app. */
internal fun HealthTracker.TrackerError.toProblem(): TrackerProblem =
    when (this) {
        HealthTracker.TrackerError.PERMISSION_ERROR -> TrackerProblem.PERMISSION
        HealthTracker.TrackerError.SDK_POLICY_ERROR -> TrackerProblem.DEVELOPER_MODE
    }
